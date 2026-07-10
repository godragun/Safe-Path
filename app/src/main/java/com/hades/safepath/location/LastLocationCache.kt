package com.hades.safepath.location

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Caches the last known coordinates for offline I'm Safe broadcasts.
 */
@Singleton
class LastLocationCache @Inject constructor(
    @ApplicationContext private val context: Context,
    private val locationManager: SafePathLocationManager
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    suspend fun getLastKnownCoordinates(): Pair<Double, Double> {
        val live = locationManager.getLastKnownLocation()
        if (live != null) {
            save(live.latitude, live.longitude)
            return live.latitude to live.longitude
        }
        val lat = prefs.getFloat(KEY_LAT, Float.NaN)
        val lon = prefs.getFloat(KEY_LON, Float.NaN)
        if (!lat.isNaN() && !lon.isNaN()) {
            return lat.toDouble() to lon.toDouble()
        }
        // Ratnapura fallback — same as DecisionEngine
        return 6.6831 to 80.3988
    }

    fun save(latitude: Double, longitude: Double) {
        prefs.edit()
            .putFloat(KEY_LAT, latitude.toFloat())
            .putFloat(KEY_LON, longitude.toFloat())
            .apply()
    }

    companion object {
        private const val PREFS = "safepath_last_location"
        private const val KEY_LAT = "lat"
        private const val KEY_LON = "lon"
    }
}
