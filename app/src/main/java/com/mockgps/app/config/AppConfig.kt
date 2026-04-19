package com.mockgps.app.config

import android.content.Context
import com.mockgps.app.R

/**
 * Central configuration manager.
 * Reads values from res/values/config.xml.
 */
class AppConfig(context: Context) {
    
    private val resources = context.resources

    val userName: String
        get() = resources.getString(R.string.config_user_name)

    val fullName: String
        get() = resources.getString(R.string.config_full_name)

    val password: String
        get() = resources.getString(R.string.config_password)

    val maxMockAllowed: Int
        get() = resources.getInteger(R.integer.config_max_mock_allowed)
}