package com.jarvisai.assistant.automation

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executors
import kotlin.coroutines.resume

sealed interface LocationResult {
    data class Success(
        val latitude: Double,
        val longitude: Double,
        val provider: String
    ) : LocationResult

    data object PermissionMissing : LocationResult
    data object ServicesDisabled : LocationResult
    data class Unavailable(val reason: String) : LocationResult
}

interface LocationProvider {
    suspend fun getCurrentLocation(timeoutMillis: Long = 8_000L): LocationResult
}

/**
 * Real Android LocationManager-backed provider (S15.6).
 * Enforces runtime location permissions and checks enabled location providers.
 * Never fabricates coordinates when permission or location services are unavailable.
 */
class AndroidLocationProvider(private val context: Context) : LocationProvider {

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    override suspend fun getCurrentLocation(timeoutMillis: Long): LocationResult {
        if (!hasLocationPermission()) return LocationResult.PermissionMissing

        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return LocationResult.Unavailable("Location service is unavailable on this device.")

        val candidates = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER
        ).filter { provider ->
            runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
        }

        if (candidates.isEmpty()) {
            return LocationResult.ServicesDisabled
        }

        // Check recent last-known fix first (within 10 minutes) for instant response.
        val now = System.currentTimeMillis()
        val recentFix = candidates.plus(LocationManager.PASSIVE_PROVIDER)
            .distinct()
            .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
            .filter { now - it.time in 0..MAX_RECENT_AGE_MS }
            .maxByOrNull { it.time }
        if (recentFix != null) {
            return LocationResult.Success(
                latitude = recentFix.latitude,
                longitude = recentFix.longitude,
                provider = recentFix.provider ?: "cached"
            )
        }

        val provider = candidates.first()
        val fresh = withTimeoutOrNull(timeoutMillis) {
            requestSingleFix(manager, provider)
        }
        return if (fresh != null) {
            LocationResult.Success(
                latitude = fresh.latitude,
                longitude = fresh.longitude,
                provider = fresh.provider ?: provider
            )
        } else {
            LocationResult.Unavailable("Could not obtain a current GPS/network location fix in time.")
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestSingleFix(manager: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { cont ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val signal = CancellationSignal()
                val executor = Executors.newSingleThreadExecutor()
                cont.invokeOnCancellation {
                    signal.cancel()
                    executor.shutdown()
                }
                runCatching {
                    manager.getCurrentLocation(provider, signal, executor) { loc ->
                        executor.shutdown()
                        if (cont.isActive) cont.resume(loc)
                    }
                }.onFailure {
                    executor.shutdown()
                    if (cont.isActive) cont.resume(null)
                }
            } else {
                @Suppress("DEPRECATION")
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        runCatching { manager.removeUpdates(this) }
                        if (cont.isActive) cont.resume(location)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(p: String?, status: Int, extras: Bundle?) = Unit
                    override fun onProviderEnabled(p: String) = Unit
                    override fun onProviderDisabled(p: String) {
                        runCatching { manager.removeUpdates(this) }
                        if (cont.isActive) cont.resume(null)
                    }
                }
                cont.invokeOnCancellation { runCatching { manager.removeUpdates(listener) } }
                runCatching {
                    @Suppress("DEPRECATION")
                    manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                }.onFailure {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }

    private companion object {
        const val MAX_RECENT_AGE_MS = 10 * 60 * 1000L
    }
}
