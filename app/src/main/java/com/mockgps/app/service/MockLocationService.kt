package com.mockgps.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.mockgps.app.MainActivity
import com.mockgps.app.R
import com.mockgps.app.location.MockLocationManager
import kotlinx.coroutines.*

/**
 * Foreground service that continuously injects mock GPS coordinates.
 * Required because Android kills background processes that access location.
 * Shows a persistent notification while spoofing is active.
 */
class MockLocationService : Service() {

    companion object {
        const val TAG = "MockLocationService"
        const val CHANNEL_ID = "mock_location_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.mockgps.app.ACTION_START"
        const val ACTION_STOP = "com.mockgps.app.ACTION_STOP"
        const val EXTRA_LATITUDE = "extra_latitude"
        const val EXTRA_LONGITUDE = "extra_longitude"
        private const val MOCK_INTERVAL_MS = 500L // Inject every 500ms
    }

    private var mockLocationManager: MockLocationManager? = null
    private var mockJob: Job? = null
    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var wakeLock: PowerManager.WakeLock? = null

    private var currentLat: Double = 0.0
    private var currentLng: Double = 0.0

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        mockLocationManager = MockLocationManager(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                currentLat = intent.getDoubleExtra(EXTRA_LATITUDE, 0.0)
                currentLng = intent.getDoubleExtra(EXTRA_LONGITUDE, 0.0)
                startMocking()
            }
            ACTION_STOP -> {
                stopMocking()
            }
        }
        return START_STICKY
    }

    private fun startMocking() {
        // Start foreground with notification IMMEDIATELY to avoid "ForegroundServiceDidNotStartInTimeException"
        startForeground(NOTIFICATION_ID, createNotification())

        // Set up the test providers
        val success = mockLocationManager?.setupProviders() ?: false
        if (!success) {
            Log.e(TAG, "Failed to set up providers. Is the app set as Mock Location provider?")
            // Broadcast failure so the activity can show a helpful dialog
            sendBroadcast(Intent("com.mockgps.app.MOCK_STATE_CHANGED").apply {
                putExtra("is_running", false)
                putExtra("setup_failed", true)
                setPackage(packageName)
            })
            stopSelf()
            return
        }

        // Start the injection loop
        mockJob?.cancel()
        mockJob = serviceScope.launch {
            while (isActive) {
                mockLocationManager?.setMockLocation(currentLat, currentLng)
                delay(MOCK_INTERVAL_MS)
            }
        }

        // Broadcast state change
        sendBroadcast(Intent("com.mockgps.app.MOCK_STATE_CHANGED").apply {
            putExtra("is_running", true)
            setPackage(packageName)
        })
        // Acquire a wake lock to keep injection running during Doze
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "MockGPS::MockLocationWakeLock"
        ).apply { acquire() }

        Log.d(TAG, "Mock location started: $currentLat, $currentLng")
    }

    private fun stopMocking() {
        mockJob?.cancel()
        mockLocationManager?.cleanup()

        // Broadcast state change
        sendBroadcast(Intent("com.mockgps.app.MOCK_STATE_CHANGED").apply {
            putExtra("is_running", false)
            setPackage(packageName)
        })

        // Release wake lock
        wakeLock?.let {
            if (it.isHeld) it.release()
        }
        wakeLock = null

        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        Log.d(TAG, "Mock location stopped")
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Mock Location Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows when GPS location is being spoofed"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        val stopIntent = Intent(this, MockLocationService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 0, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("📍 GPS Spoofing Active")
            .setContentText("Location: %.6f, %.6f".format(currentLat, currentLng))
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true)
            .setContentIntent(openPendingIntent)
            .addAction(R.drawable.ic_stop, "Stop", stopPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        mockJob?.cancel()
        serviceScope.cancel()
        mockLocationManager?.cleanup()
        wakeLock?.let {
            if (it.isHeld) it.release()
        }
        wakeLock = null
        super.onDestroy()
    }
}
