package com.mockgps.app.data

import java.util.UUID

/**
 * Data class representing a saved/favorite location.
 */
data class FavoriteLocation(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val timestamp: Long = System.currentTimeMillis()
)
