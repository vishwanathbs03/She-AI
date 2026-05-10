package com.safety.she

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.location.Location
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.google.firebase.database.FirebaseDatabase
import kotlin.math.abs

class SOSManager(private val context: Context) {

    companion object {
        const val PREFS_NAME = "SOS_PREFS"
        const val KEY_NAME = "user_name"
        const val KEY_USER_PHONE = "user_phone"
        const val KEY_EMERGENCY = "emergency_contact"
        const val TRACKING_PATH = "tracking"
        private const val TAG = "SOSManager"
        const val TRACKING_TIMEOUT_MS = 10 * 60 * 1000L // 10 minutes
    }

    // Firebase
    private val trackingRef = FirebaseDatabase.getInstance().getReference(TRACKING_PATH)

    // Auto-timeout tracking
    private val trackingTimeouts = mutableMapOf<String, android.os.Handler>()
    private val lastSentLocation = mutableMapOf<String, Location>()
    private val lastSentAtMs = mutableMapOf<String, Long>()


    // Callback interface for async Firebase operations
    interface FirebaseCallback {
        fun onSuccess(trackingUrl: String)
        fun onError(error: String)
    }

    // ================= PROFILE =================

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getEmergencyContact(): String {
        val number = prefs.getString(KEY_EMERGENCY, "") ?: ""
        Log.d(TAG, "getEmergencyContact: $number")
        return number
    }

    fun getName(): String {
        val name = prefs.getString(KEY_NAME, "Guest User") ?: "Guest User"
        Log.d(TAG, "getName: $name")
        return name
    }

    fun getUserPhone(): String {
        val phone = prefs.getString(KEY_USER_PHONE, "") ?: ""
        Log.d(TAG, "getUserPhone: $phone")
        return phone
    }

    fun saveProfile(name: String, phone: String, emergencyContact: String) {
        prefs.edit()
            .putString(KEY_NAME, name)
            .putString(KEY_USER_PHONE, phone)
            .putString(KEY_EMERGENCY, emergencyContact)
            .apply()
        Log.d(TAG, "Profile saved: name=$name, phone=$phone, contact=$emergencyContact")
    }

    fun hasEmergencyContact(): Boolean {
        val number = getEmergencyContact()
        val hasContact = number.isNotBlank() && number.length >= 7
        Log.d(TAG, "hasEmergencyContact: $hasContact (number length: ${number.length})")
        return hasContact
    }

    // ================= LIVE TRACKING =================

    fun startLiveTracking(sessionId: String, location: Location, callback: FirebaseCallback): String {
        val userName = getName()
        val now = System.currentTimeMillis()

        val locationData = mapOf(
            "lat" to location.latitude,
            "lng" to location.longitude,
            "speed" to safeSpeed(location),
            "heading" to safeHeading(location),
            "accuracy" to location.accuracy,
            "timestamp" to now,
            "time" to now, // backward compatibility with existing tracker UI
            "emergency" to true,
            "battery" to getBatteryPercent(),
            "status" to "LIVE",
            "active" to true,
            "name" to userName
        )

        Log.d(TAG, "Starting live tracking: sessionId=$sessionId")
        Log.d(TAG, "Location: lat=${location.latitude}, lng=${location.longitude}, accuracy=${location.accuracy}")
        Log.d(TAG, "User name: $userName")

        Toast.makeText(context, "📍 Uploading location to Firebase...", Toast.LENGTH_SHORT).show()

        trackingRef.child(sessionId).setValue(locationData)
            .addOnSuccessListener {
                Log.d(TAG, "Firebase upload SUCCESS for session: $sessionId")
                Toast.makeText(context, "✅ Location uploaded to Firebase", Toast.LENGTH_SHORT).show()
                lastSentLocation[sessionId] = Location(location)
                lastSentAtMs[sessionId] = now

                // Start 10-minute auto-timeout
                startTrackingTimeout(sessionId)

                val cacheBuster = System.currentTimeMillis()
                val trackingUrl = "https://sheai-60044.web.app/track.html?id=$sessionId&t=$cacheBuster"
                Log.d(TAG, "Tracking URL: $trackingUrl")
                callback.onSuccess(trackingUrl)
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "Firebase upload FAILED: ${e.message}", e)
                Toast.makeText(
                    context,
                    "❌ Upload failed: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
                callback.onError("Firebase upload failed: ${e.message}")
            }

        val cacheBuster = System.currentTimeMillis()
        return "https://sheai-60044.web.app/track.html?id=$sessionId&t=$cacheBuster"
    }

    fun startTrackingTimeout(sessionId: String) {
        Log.d(TAG, "Starting ${TRACKING_TIMEOUT_MS / 1000 / 60}-minute timeout for session: $sessionId")
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        trackingTimeouts[sessionId] = handler

        handler.postDelayed({
            Log.d(TAG, "Auto-timeout reached for session: $sessionId")
            endTrackingSession(sessionId)
            trackingTimeouts.remove(sessionId)
            Toast.makeText(context, "⏱️ SOS tracking auto-stopped after 10 minutes", Toast.LENGTH_LONG).show()
        }, TRACKING_TIMEOUT_MS)
    }

    fun cancelTrackingTimeout(sessionId: String) {
        trackingTimeouts.remove(sessionId)?.let { handler ->
            handler.removeCallbacksAndMessages(null)
            Log.d(TAG, "Tracking timeout cancelled for session: $sessionId")
        }
    }

    fun updateTrackingLocation(sessionId: String, location: Location) {
        if (sessionId.isEmpty()) {
            Log.w(TAG, "updateTrackingLocation: empty sessionId")
            return
        }
        if (location.accuracy > 50f) {
            Log.w(TAG, "Ignoring noisy GPS fix: accuracy=${location.accuracy}m")
            return
        }
        val now = System.currentTimeMillis()
        val prevLocation = lastSentLocation[sessionId]
        val prevTime = lastSentAtMs[sessionId] ?: 0L
        val movedMeters = prevLocation?.distanceTo(location) ?: Float.MAX_VALUE
        val headingDelta = if (prevLocation != null && location.hasBearing()) {
            abs(location.bearing - prevLocation.bearing)
        } else {
            180f
        }
        val tooSoon = (now - prevTime) < 850L
        val almostSamePlace = movedMeters < 2f && headingDelta < 8f
        if (tooSoon || almostSamePlace) {
            Log.d(
                TAG,
                "Skipped duplicate/noisy write for $sessionId (moved=${"%.2f".format(movedMeters)}m, dt=${now - prevTime}ms)"
            )
            return
        }

        val updates = mapOf<String, Any>(
            "lat" to location.latitude,
            "lng" to location.longitude,
            "speed" to safeSpeed(location),
            "heading" to safeHeading(location),
            "accuracy" to location.accuracy,
            "timestamp" to now,
            "time" to now, // backward compatibility
            "battery" to getBatteryPercent(),
            "status" to if (location.accuracy > 25f) "GPS_WEAK" else "UPDATING",
            "emergency" to true,
            "active" to true
        )

        Log.d(TAG, "Updating location for session $sessionId: lat=${location.latitude}, lng=${location.longitude}")

        trackingRef.child(sessionId).updateChildren(updates)
            .addOnSuccessListener {
                Log.d(TAG, "Location update SUCCESS")
                lastSentLocation[sessionId] = Location(location)
                lastSentAtMs[sessionId] = now
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "Location update FAILED: ${e.message}", e)
            }
    }

    fun endTrackingSession(sessionId: String) {
        if (sessionId.isEmpty()) {
            Log.w(TAG, "endTrackingSession: empty sessionId")
            return
        }
        Log.d(TAG, "Ending tracking session: $sessionId")
        val now = System.currentTimeMillis()
        trackingRef.child(sessionId).updateChildren(
            mapOf(
                "active" to false,
                "emergency" to false,
                "status" to "ENDED",
                "timestamp" to now,
                "time" to now
            )
        )
        lastSentLocation.remove(sessionId)
        lastSentAtMs.remove(sessionId)
    }

    fun updateTrackingStatus(sessionId: String, status: String) {
        if (sessionId.isEmpty()) return
        val now = System.currentTimeMillis()
        trackingRef.child(sessionId).updateChildren(
            mapOf(
                "status" to status,
                "timestamp" to now,
                "time" to now,
                "active" to true
            )
        ).addOnFailureListener { e ->
            Log.w(TAG, "updateTrackingStatus failed: ${e.message}")
        }
    }

    private fun safeSpeed(location: Location): Float {
        return if (location.hasSpeed() && location.speed >= 0f) location.speed else 0f
    }

    private fun safeHeading(location: Location): Float {
        return if (location.hasBearing()) location.bearing else 0f
    }

    private fun getBatteryPercent(): Int {
        return try {
            val batteryStatus = context.registerReceiver(
                null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            )
            val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) (level * 100) / scale else -1
        } catch (e: Exception) {
            Log.w(TAG, "Could not read battery percent: ${e.message}")
            -1
        }
    }

    // ================= SMS =================

    fun openSMS(trackingLink: String, emergencyContact: String) {
        Log.d(TAG, "openSMS: contact=$emergencyContact, link=$trackingLink")

        if (emergencyContact.isEmpty()) {
            Log.e(TAG, "openSMS: No emergency contact set")
            Toast.makeText(context, "❌ No emergency contact set!", Toast.LENGTH_LONG).show()
            return
        }

        val message = """🚨 SOS ALERT!
I need help immediately.

📍 Live Location:
$trackingLink

Please help me!"""

        Log.d(TAG, "SMS Message: $message")

        // Use ACTION_SENDTO for better compatibility across devices
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:$emergencyContact")
            putExtra("sms_body", message)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            context.startActivity(intent)
            Log.d(TAG, "SMS app opened successfully")
        } catch (e: Exception) {
            Log.e(TAG, "SMS app not found: ${e.message}", e)
            // Fallback to ACTION_VIEW
            try {
                val fallbackIntent = Intent(Intent.ACTION_VIEW).apply {
                    data = Uri.parse("smsto:$emergencyContact")
                    putExtra("sms_body", message)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallbackIntent)
                Log.d(TAG, "SMS app opened with fallback intent")
            } catch (e2: Exception) {
                Log.e(TAG, "SMS app not found even with fallback: ${e2.message}", e2)
                Toast.makeText(context, "SMS app not found", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ================= CALL =================

    fun hasCallPermission(): Boolean {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED
        Log.d(TAG, "hasCallPermission: $hasPermission")
        return hasPermission
    }

    fun makeCall(emergencyContact: String): Boolean {
        Log.d(TAG, "makeCall: contact=$emergencyContact")

        if (emergencyContact.isEmpty()) {
            Log.e(TAG, "makeCall: No emergency contact")
            Toast.makeText(context, "No emergency contact to call!", Toast.LENGTH_LONG).show()
            return false
        }

        return if (hasCallPermission()) {
            Log.d(TAG, "Has call permission, using ACTION_CALL")
            val intent = Intent(Intent.ACTION_CALL).apply {
                data = Uri.parse("tel:$emergencyContact")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            try {
                context.startActivity(intent)
                Log.d(TAG, "Call initiated successfully")
                true
            } catch (e: Exception) {
                Log.e(TAG, "Call failed: ${e.message}", e)
                openDialer(emergencyContact)
                false
            }
        } else {
            Log.d(TAG, "No call permission, using ACTION_DIAL fallback")
            openDialer(emergencyContact)
            true
        }
    }

    private fun openDialer(phoneNumber: String) {
        Log.d(TAG, "openDialer: $phoneNumber")
        val intent = Intent(Intent.ACTION_DIAL).apply {
            data = Uri.parse("tel:$phoneNumber")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            context.startActivity(intent)
            Log.d(TAG, "Dialer opened successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Could not open dialer: ${e.message}", e)
            Toast.makeText(context, "Could not open dialer", Toast.LENGTH_SHORT).show()
        }
    }
}