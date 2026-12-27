package com.powerbank.finder

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.core.location.LocationCompat
import androidx.core.app.ActivityCompat
import androidx.core.location.LocationManagerCompat
import android.os.CancellationSignal
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

class LocationHelper(private val context: Context) {
    private val lm = context.getSystemService(LocationManager::class.java)

    private fun granted(permission: String) =
        ActivityCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun hasPermission() = granted(Manifest.permission.ACCESS_COARSE_LOCATION) ||
        granted(Manifest.permission.ACCESS_FINE_LOCATION)

    fun enabled() = LocationManagerCompat.isLocationEnabled(lm)

    private fun providers() = listOfNotNull(
        LocationManager.FUSED_PROVIDER,
        LocationManager.NETWORK_PROVIDER,
        LocationManager.GPS_PROVIDER.takeIf { granted(Manifest.permission.ACCESS_FINE_LOCATION) }
    ).filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }

    fun hasRadioProvider() = providers().any { it != LocationManager.FUSED_PROVIDER }

    private fun fresh(fix: Location): Boolean {
        val elapsed = SystemClock.elapsedRealtime() - LocationCompat.getElapsedRealtimeMillis(fix)
        return elapsed in 0L..30_000L && valid(fix)
    }

    private fun valid(fix: Location) = fix.latitude in -90.0..90.0 &&
        fix.longitude in -180.0..180.0 && (fix.latitude != 0.0 || fix.longitude != 0.0) &&
        (!fix.hasAccuracy() || fix.accuracy in 0f..5000f)

    @android.annotation.SuppressLint("MissingPermission")
    private suspend fun current(provider: String): Location? =
        suspendCancellableCoroutine { cont ->
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            try {
                LocationManagerCompat.getCurrentLocation(lm, provider, signal,
                    androidx.core.content.ContextCompat.getMainExecutor(context)) { fix ->
                    if (cont.isActive) cont.resume(fix?.takeIf(::fresh))
                }
            } catch (_: SecurityException) {
                if (cont.isActive) cont.resume(null)
            } catch (_: IllegalArgumentException) {
                if (cont.isActive) cont.resume(null)
            }
        }

    // Passive providers only supply existing fixes. Never wait on them for a new one.
    @android.annotation.SuppressLint("MissingPermission")
    suspend fun locate(fallback: suspend () -> Location?): Location? {
        if (!hasPermission() || !enabled()) return null
        val active = providers()
        val recent = (active + LocationManager.PASSIVE_PROVIDER).mapNotNull { provider ->
            runCatching { lm.getLastKnownLocation(provider) }.getOrNull()?.takeIf(::fresh)
        }.minByOrNull { if (it.hasAccuracy()) it.accuracy else Float.MAX_VALUE }
        if (recent != null && recent.hasAccuracy() && recent.accuracy <= 100f) return recent

        return coroutineScope {
            val results = Channel<Location?>(active.size + 1)
            val requests = active.map { provider ->
                launch { results.send(withTimeoutOrNull(15_000) { current(provider) }) }
            } + launch {
                // A fast system fix needs no additional SDK location request.
                if (active.isNotEmpty()) delay(1_500)
                val fix = if (hasPermission() && enabled()) withTimeoutOrNull(10_000) { fallback() } else null
                results.send(fix?.takeIf(::valid))
            }
            try {
                for (i in requests.indices) {
                    val fix = results.receive()
                    if (fix != null) return@coroutineScope fix
                }
                recent?.takeIf(::fresh)
            } finally {
                requests.forEach { it.cancel() }
            }
        }
    }
}
