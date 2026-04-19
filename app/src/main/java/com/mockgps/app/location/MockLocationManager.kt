package com.mockgps.app.location

import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Build
import android.os.SystemClock
import android.util.Log

/**
 * Core mock location engine.
 * Registers test providers and continuously injects fake GPS coordinates
 * into both GPS and Network providers for full system-wide coverage.
 */
class MockLocationManager(private val context: Context) {

    companion object {
        private const val TAG = "MockLocationManager"
        private val PROVIDERS = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER
        )
    }

    private val locationManager: LocationManager =
        context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private var isRunning = false

    /**
     * Initialize test providers for both GPS and Network.
     * Must be called before injecting locations.
     * The app must be set as the Mock Location App in Developer Options.
     */
    fun setupProviders(): Boolean {
        return try {
            for (provider in PROVIDERS) {
                try {
                    locationManager.removeTestProvider(provider)
                } catch (e: Exception) {
                    // Provider might not exist yet, that's fine
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    locationManager.addTestProvider(
                        provider,
                        false, // requiresNetwork
                        false, // requiresSatellite
                        false, // requiresCell
                        false, // hasMonetaryCost
                        true,  // supportsAltitude
                        true,  // supportsSpeed
                        true,  // supportsBearing
                        ProviderProperties.POWER_USAGE_LOW,
                        ProviderProperties.ACCURACY_FINE
                    )
                } else {
                    @Suppress("DEPRECATION")
                    locationManager.addTestProvider(
                        provider,
                        false, // requiresNetwork
                        false, // requiresSatellite
                        false, // requiresCell
                        false, // hasMonetaryCost
                        true,  // supportsAltitude
                        true,  // supportsSpeed
                        true,  // supportsBearing
                        android.location.Criteria.POWER_LOW,
                        android.location.Criteria.ACCURACY_FINE
                    )
                }

                locationManager.setTestProviderEnabled(provider, true)
            }
            isRunning = true
            Log.d(TAG, "Test providers set up successfully")
            true
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException: App is not set as mock location provider", e)
            false
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set up test providers", e)
            false
        }
    }

    /**
     * Inject a mock location into all registered test providers.
     * Call this repeatedly (every ~500ms) through a loop.
     */
    fun setMockLocation(latitude: Double, longitude: Double) {
        if (!isRunning) return

        for (provider in PROVIDERS) {
            try {
                val location = Location(provider).apply {
                    this.latitude = latitude
                    this.longitude = longitude
                    this.altitude = 10.0 // Meters above sea level
                    this.accuracy = 3.0f // Very accurate (3 meters)
                    this.speed = 0.0f
                    this.bearing = 0.0f
                    this.time = System.currentTimeMillis()
                    this.elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()

                    // Required for some devices/APIs
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        this.bearingAccuracyDegrees = 0.1f
                        this.verticalAccuracyMeters = 0.1f
                        this.speedAccuracyMetersPerSecond = 0.01f
                    }
                }

                locationManager.setTestProviderLocation(provider, location)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to set mock location for $provider", e)
            }
        }
    }

    /**
     * Clean up: disable and remove all test providers.
     * Always call this when stopping the mock.
     */
    fun cleanup() {
        isRunning = false
        for (provider in PROVIDERS) {
            try {
                locationManager.setTestProviderEnabled(provider, false)
                locationManager.removeTestProvider(provider)
            } catch (e: Exception) {
                Log.e(TAG, "Error cleaning up provider $provider", e)
            }
        }
        Log.d(TAG, "Test providers cleaned up")
    }

    fun isActive(): Boolean = isRunning
}
