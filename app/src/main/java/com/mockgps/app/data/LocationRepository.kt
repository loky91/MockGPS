package com.mockgps.app.data

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Repository for managing saved/favorite locations using SharedPreferences.
 * Simple JSON serialization via Gson.
 */
class LocationRepository(context: Context) {

    companion object {
        private const val PREFS_NAME = "mock_gps_prefs"
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_LAST_LAT = "last_latitude"
        private const val KEY_LAST_LNG = "last_longitude"
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson = Gson()

    /**
     * Save a location to favorites.
     */
    fun saveFavorite(location: FavoriteLocation) {
        val favorites = getFavorites().toMutableList()
        favorites.add(0, location) // Add to top
        if (favorites.size > 50) { // Keep max 50
            favorites.removeAt(favorites.size - 1)
        }
        val json = gson.toJson(favorites)
        prefs.edit().putString(KEY_FAVORITES, json).apply()
    }

    /**
     * Get all saved favorite locations.
     */
    fun getFavorites(): List<FavoriteLocation> {
        val json = prefs.getString(KEY_FAVORITES, null) ?: return emptyList()
        val type = object : TypeToken<List<FavoriteLocation>>() {}.type
        return try {
            gson.fromJson(json, type)
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Remove a favorite by ID.
     */
    fun removeFavorite(id: String) {
        val favorites = getFavorites().toMutableList()
        favorites.removeAll { it.id == id }
        val json = gson.toJson(favorites)
        prefs.edit().putString(KEY_FAVORITES, json).apply()
    }

    /**
     * Save the last used location for quick resume.
     */
    fun saveLastLocation(lat: Double, lng: Double) {
        prefs.edit()
            .putString(KEY_LAST_LAT, lat.toString())
            .putString(KEY_LAST_LNG, lng.toString())
            .apply()
    }

    /**
     * Get the last used location, or null if none saved.
     */
    fun getLastLocation(): Pair<Double, Double>? {
        val latStr = prefs.getString(KEY_LAST_LAT, null) ?: return null
        val lngStr = prefs.getString(KEY_LAST_LNG, null) ?: return null
        val lat = latStr.toDoubleOrNull() ?: return null
        val lng = lngStr.toDoubleOrNull() ?: return null
        return Pair(lat, lng)
    }
}
