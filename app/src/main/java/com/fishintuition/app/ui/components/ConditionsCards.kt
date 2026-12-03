package com.fishintuition.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fishintuition.app.ui.SkyToday
import com.fishintuition.app.ui.WeatherUi
import com.fishintuition.app.ui.theme.*
import com.fishintuition.core.conditions.SunTimes
import com.fishintuition.core.model.EnvironmentalConditions
import com.fishintuition.core.model.TimeOfDay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private fun clock(ms: Long, zone: TimeZone): String =
    SimpleDateFormat("h:mm a", Locale.US).apply { timeZone = zone }.format(Date(ms))

/** Weather status under the conditions boxes: get, loading, failed, refresh, water estimate. */
@Composable
fun WeatherStatusRow(
    weather: WeatherUi,
    hasArea: Boolean,
    conditions: EnvironmentalConditions,
    onGetWeather: () -> Unit,
    onUseWaterEstimate: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
        when (weather) {
            WeatherUi.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = HydroCyan)
                Spacer(Modifier.width(8.dp))
                Text("Getting the weather…", color = TextSecondary, fontSize = 11.sp)
            }
            is WeatherUi.Failed -> Column {
                Text(weather.message, color = StrikeAmber, fontSize = 11.sp, modifier = Modifier.testTag("weather_failed"))
                TextButton(onClick = onGetWeather, contentPadding = PaddingValues(0.dp)) {
                    Text("Try again", color = HydroCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            is WeatherUi.Ready -> TextButton(onClick = onGetWeather, contentPadding = PaddingValues(0.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = null, tint = HydroCyan, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Refresh weather", color = HydroCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            WeatherUi.Idle -> OutlinedButton(
                onClick = onGetWeather,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().testTag("get_weather")
            ) {
                Icon(Icons.Default.MyLocation, contentDescription = null, tint = HydroCyan, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (hasArea) "Get today's weather" else "Get today's weather where I am",
                    color = HydroCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold
                )
            }
        }

        val estimate = (weather as? WeatherUi.Ready)?.reading?.waterTempEstimateF
        if (conditions.waterTempF == null && estimate != null) {
            Spacer(Modifier.height(6.dp))
            Surface(shape = RoundedCornerShape(10.dp), color = NcCardElevated) {
                Column(Modifier.padding(10.dp)) {
                    Text("Water temperature estimate: about $estimate°F", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "From the last 7 days of air temperature. Shallow water roughly follows it; deep or spring-fed water won't. A thermometer beats this.",
                        color = TextMuted, fontSize = 10.sp, lineHeight = 13.sp
                    )
                    TextButton(onClick = onUseWaterEstimate, contentPadding = PaddingValues(0.dp), modifier = Modifier.testTag("use_water_estimate")) {
                        Text("Use this estimate", color = HydroCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** Sun, moon and season for today, computed on the phone. */
@Composable
fun SkyTodayCard(sky: SkyToday, modifier: Modifier = Modifier) {
    val zone = sky.zone
    val sun = sky.slots.sun
    Card(
        modifier = modifier.fillMaxWidth().testTag("sky_today"),
        colors = CardDefaults.cardColors(containerColor = NcCard),
        shape = RoundedCornerShape(18.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, NcBorder)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.WbTwilight, contentDescription = null, tint = StrikeAmber, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("SUN, MOON & SEASON", color = StrikeAmber, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
            }
            Spacer(Modifier.height(8.dp))
            when {
                sun?.sunriseMs != null && sun.sunsetMs != null -> Text(
                    "Sunrise ${clock(sun.sunriseMs!!, zone)} · Sunset ${clock(sun.sunsetMs!!, zone)}",
                    color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold
                )
                sun?.polar == SunTimes.Polar.SUN_UP_ALL_DAY -> Text("The sun stays up all day here today.", color = TextPrimary, fontSize = 13.sp)
                sun?.polar == SunTimes.Polar.SUN_DOWN_ALL_DAY -> Text("The sun doesn't rise here today.", color = TextPrimary, fontSize = 13.sp)
            }
            val dawn = sky.slots.ranges.getValue(TimeOfDay.DAWN)
            val dusk = sky.slots.ranges.getValue(TimeOfDay.DUSK)
            Text(
                "Best light: ${clock(dawn.first, zone)}–${clock(dawn.last, zone)} and ${clock(dusk.first, zone)}–${clock(dusk.last, zone)}",
                color = TextSecondary, fontSize = 11.sp
            )
            if (sky.slots.approximate) {
                Text("Approximate: pick a place or use your location for exact times.", color = StrikeAmber, fontSize = 10.sp)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "${sky.moon.phase.label} (${(sky.moon.illumination * 100).toInt()}% lit)",
                color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold
            )
            Text(sky.moon.phase.tip, color = TextSecondary, fontSize = 11.sp, lineHeight = 14.sp)
            Spacer(Modifier.height(8.dp))
            Text(sky.season.title, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            sky.season.lines.forEach { Text("• $it", color = TextSecondary, fontSize = 11.sp, lineHeight = 14.sp) }
            sky.season.note?.let { Text(it, color = TextMuted, fontSize = 10.sp, lineHeight = 13.sp) }
        }
    }
}
