package com.fishintuition.app.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** A real position from the phone, with how sure it is. */
data class LocationFix(
    val lat: Double,
    val lng: Double,
    /** Radius in meters the phone is ~68% sure about. Null if it didn't say. */
    val accuracyM: Float?,
    /** How old the fix is when we got it. */
    val ageMs: Long,
    /** True when this is the phone's last saved position, not a fresh one. */
    val lastKnown: Boolean
) {
    /** "±12 m", "±1.4 km" */
    val accuracyText: String?
        get() = accuracyM?.let { if (it < 1000) "±${it.toInt()} m" else "±${"%.1f".format(it / 1000)} km" }

    /** Over ~200 m the dot can be on the wrong side of a lake. */
    val isRough: Boolean get() = (accuracyM ?: Float.MAX_VALUE) > 200f
}

sealed class LocationResult {
    data class Ok(val fix: LocationFix) : LocationResult()
    object NoPermission : LocationResult()
    /** Location is off, or no fix came in time. Never replaced with a made-up point. */
    object Unavailable : LocationResult()
}

object DeviceLocation {
    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /**
     * A fresh fix (GPS when allowed, ~10 s), then a balanced-power fix (~6 s),
     * then the phone's last known position. Null-free: if all three fail, the
     * caller gets [LocationResult.Unavailable] and should offer place search.
     */
    @SuppressLint("MissingPermission")
    suspend fun current(context: Context): LocationResult {
        if (!hasPermission(context)) return LocationResult.NoPermission
        val client = LocationServices.getFusedLocationProviderClient(context)

        suspend fun fresh(priority: Int, timeoutMs: Long): Location? {
            val cts = CancellationTokenSource()
            val request = CurrentLocationRequest.Builder()
                .setPriority(priority)
                .setDurationMillis(timeoutMs)
                .setMaxUpdateAgeMillis(30_000)
                .build()
            return try {
                withTimeoutOrNull(timeoutMs + 1_000) { client.getCurrentLocation(request, cts.token).await() }
            } catch (e: Exception) {
                null
            } finally {
                cts.cancel()
            }
        }

        val loc = fresh(Priority.PRIORITY_HIGH_ACCURACY, 10_000)
            ?: fresh(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 6_000)
        if (loc != null) return LocationResult.Ok(loc.toFix(lastKnown = false))

        val last = try { client.lastLocation.await() } catch (e: Exception) { null }
        return if (last != null) LocationResult.Ok(last.toFix(lastKnown = true)) else LocationResult.Unavailable
    }

    private fun Location.toFix(lastKnown: Boolean) = LocationFix(
        lat = latitude,
        lng = longitude,
        accuracyM = if (hasAccuracy()) accuracy else null,
        ageMs = ((SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos) / 1_000_000).coerceAtLeast(0),
        lastKnown = lastKnown
    )

    private suspend fun <T> Task<T>.await(): T? = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { if (cont.isActive) cont.resume(it) }
        addOnFailureListener { if (cont.isActive) cont.resume(null) }
        addOnCanceledListener { if (cont.isActive) cont.resume(null) }
    }
}
