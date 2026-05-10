package com.safety.she

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

class ForegroundTrackingService : Service() {

    companion object {
        private const val TAG = "FgTrackingService"
        private const val CHANNEL_ID = "sos_tracking_channel"
        private const val NOTIFICATION_ID = 1771

        const val ACTION_START = "com.safety.she.action.START_TRACKING"
        const val ACTION_STOP = "com.safety.she.action.STOP_TRACKING"
        const val EXTRA_SESSION_ID = "extra_session_id"

        fun buildStartIntent(context: Context, sessionId: String): Intent {
            return Intent(context, ForegroundTrackingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_SESSION_ID, sessionId)
            }
        }

        fun buildStopIntent(context: Context): Intent {
            return Intent(context, ForegroundTrackingService::class.java).apply {
                action = ACTION_STOP
            }
        }
    }

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var sosManager: SOSManager
    private var locationCallback: LocationCallback? = null
    private var activeSessionId: String? = null
    private var isUpdating = false

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        sosManager = SOSManager(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                Log.d(TAG, "Stop action received")
                stopTrackingAndService()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val sessionId = intent.getStringExtra(EXTRA_SESSION_ID).orEmpty()
                if (sessionId.isBlank()) {
                    Log.e(TAG, "Cannot start foreground tracking without session ID")
                    stopSelf()
                    return START_NOT_STICKY
                }

                if (activeSessionId == sessionId && isUpdating) {
                    Log.d(TAG, "Tracking already active for session=$sessionId (duplicate start ignored)")
                    updateNotification("SOS active • session running")
                    return START_STICKY
                }

                activeSessionId = sessionId
                startForeground(NOTIFICATION_ID, buildNotification("SOS active • acquiring GPS..."))
                startLocationStreaming(sessionId)
                return START_STICKY
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        stopLocationStreaming()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("MissingPermission")
    private fun startLocationStreaming(sessionId: String) {
        val hasFineLocation = ContextCompat.checkSelfPermission(
            this,
            android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFineLocation) {
            Log.e(TAG, "Fine location permission missing. Cannot start foreground tracking.")
            sosManager.updateTrackingStatus(sessionId, "PERMISSION_MISSING")
            stopTrackingAndService()
            return
        }

        stopLocationStreaming()
        isUpdating = true
        sosManager.updateTrackingStatus(sessionId, "LIVE")
        updateNotification("SOS active • live tracking running")

        val locationRequest = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY,
            2000L
        ).apply {
            setMinUpdateIntervalMillis(1000L)
            setMaxUpdateDelayMillis(3000L)
            setWaitForAccurateLocation(false)
        }.build()

        locationCallback = object : LocationCallback() {
            override fun onLocationAvailability(availability: LocationAvailability) {
                if (!availability.isLocationAvailable) {
                    sosManager.updateTrackingStatus(sessionId, "GPS_WEAK")
                    updateNotification("SOS active • waiting for GPS fix")
                }
            }

            override fun onLocationResult(result: LocationResult) {
                val location = result.lastLocation ?: return
                handleLocation(sessionId, location)
            }
        }

        fusedLocationClient.requestLocationUpdates(locationRequest, locationCallback!!, Looper.getMainLooper())
        fusedLocationClient.lastLocation.addOnSuccessListener { lastKnown ->
            if (lastKnown != null) {
                handleLocation(sessionId, lastKnown)
            }
        }
    }

    private fun handleLocation(sessionId: String, location: Location) {
        if (location.accuracy > 50f) {
            sosManager.updateTrackingStatus(sessionId, "GPS_WEAK")
            updateNotification("SOS active • weak GPS (${location.accuracy.toInt()}m)")
            return
        }
        sosManager.updateTrackingLocation(sessionId, location)
        updateNotification("SOS active • live tracking running")
    }

    private fun stopLocationStreaming() {
        locationCallback?.let { callback ->
            fusedLocationClient.removeLocationUpdates(callback)
        }
        locationCallback = null
        isUpdating = false
    }

    private fun stopTrackingAndService() {
        activeSessionId?.let { sessionId ->
            sosManager.endTrackingSession(sessionId)
            sosManager.cancelTrackingTimeout(sessionId)
        }
        activeSessionId = null
        stopLocationStreaming()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "SHE SOS Live Tracking",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Foreground tracking during active SOS emergencies"
        }
        manager.createNotificationChannel(channel)
    }

    private fun updateNotification(text: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun buildNotification(contentText: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java)
        val launchPendingIntent = PendingIntent.getActivity(
            this,
            1001,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = buildStopIntent(this)
        val stopPendingIntent = PendingIntent.getService(
            this,
            1002,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("SHE SOS Active")
            .setContentText(contentText)
            .setContentIntent(launchPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPendingIntent)
            .build()
    }
}
