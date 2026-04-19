package com.mockgps.app.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.mockgps.app.data.FavoriteLocation
import com.mockgps.app.data.LocationRepository

/**
 * ViewModel for the main map screen.
 * Manages selected location, spoofing state, and favorites.
 */
class MapViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = LocationRepository(application)

    // Selected location on map
    private val _selectedLat = MutableLiveData<Double>(28.6139) // Default: New Delhi
    val selectedLat: LiveData<Double> = _selectedLat

    private val _selectedLng = MutableLiveData<Double>(77.2090)
    val selectedLng: LiveData<Double> = _selectedLng

    // Whether mock location service is active
    private val _isMocking = MutableLiveData<Boolean>(false)
    val isMocking: LiveData<Boolean> = _isMocking

    // Favorites list
    private val _favorites = MutableLiveData<List<FavoriteLocation>>()
    val favorites: LiveData<List<FavoriteLocation>> = _favorites

    // Status message
    private val _statusMessage = MutableLiveData<String>()
    val statusMessage: LiveData<String> = _statusMessage

    init {
        loadFavorites()
        // Restore last location
        repository.getLastLocation()?.let { (lat, lng) ->
            _selectedLat.value = lat
            _selectedLng.value = lng
        }
    }

    fun setSelectedLocation(lat: Double, lng: Double) {
        _selectedLat.value = lat
        _selectedLng.value = lng
        repository.saveLastLocation(lat, lng)
    }

    fun setMockingState(isActive: Boolean) {
        _isMocking.value = isActive
    }

    fun saveFavorite(name: String) {
        val lat = _selectedLat.value ?: return
        val lng = _selectedLng.value ?: return
        val favorite = FavoriteLocation(
            name = name,
            latitude = lat,
            longitude = lng
        )
        repository.saveFavorite(favorite)
        loadFavorites()
        _statusMessage.value = "Location saved: $name"
    }

    fun removeFavorite(id: String) {
        repository.removeFavorite(id)
        loadFavorites()
    }

    fun loadFavorites() {
        _favorites.value = repository.getFavorites()
    }

    fun setStatus(message: String) {
        _statusMessage.value = message
    }
}
