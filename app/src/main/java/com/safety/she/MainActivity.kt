package com.safety.she

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.speech.RecognizerIntent
import android.util.Log
import android.view.HapticFeedbackConstants
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.gms.location.*
import com.google.firebase.auth.FirebaseAuth
import java.util.*

class MainActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "MainActivity"
        // For Android emulator use: http://10.0.2.2:3000
        // For physical devices, replace with your laptop LAN IP (e.g. http://192.168.1.20:3000)
        private const val SAFE_ROUTE_API_BASE = "http://192.168.1.31:3000"
        private const val SAFE_ROUTE_PAGE_FALLBACK = "https://sheai-60044.web.app/safe-route.html"
    }

    // UI Components
    private lateinit var statusText: TextView
    private lateinit var tvLatitude: TextView
    private lateinit var tvLongitude: TextView
    private lateinit var tvUserName: TextView
    private lateinit var tvEmergencyContact: TextView
    private lateinit var btnSOS: Button
    private lateinit var btnVoiceSOS: Button
    private lateinit var btnProfile: Button
    private lateinit var btnRoute: Button
    private lateinit var btnStopTracking: Button
    private lateinit var btnImSafe: Button
    private lateinit var btnLogout: Button

    // Managers
    private lateinit var sosManager: SOSManager
    private lateinit var sensorHandler: SensorHandler
    private lateinit var fusedLocationClient: FusedLocationProviderClient

    // Location tracking
    private var currentLocation: Location? = null
    private var currentSessionId: String? = null
    private var lastLocationUpdate: Long = 0
    private var isSOSInProgress = false
    private var locationCallback: LocationCallback? = null
    private var isTrackingForSOS = false

    // Voice
    private val VOICE_CODE = 100

    // Permissions
    private val LOCATION_PERMISSIONS = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION
    )

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.all { it.value }
        if (allGranted) {
            Log.d(TAG, "Location permissions granted")
            startLocationUpdates()
            maybeRequestBackgroundLocationPermission()
            maybeRequestNotificationPermission()
        } else {
            val denied = permissions.filter { !it.value }.keys.joinToString()
            Log.e(TAG, "Location permissions denied: $denied")
            Toast.makeText(this, "Location permission denied: $denied", Toast.LENGTH_LONG).show()
        }
    }

    private val callPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            Log.d(TAG, "Call permission granted")
            performCall()
        } else {
            Log.w(TAG, "Call permission denied - using dialer fallback")
            updateStatus("⚠️ Call permission denied")
            // Fallback to dialer
            val contact = sosManager.getEmergencyContact()
            if (contact.isNotEmpty()) {
                val intent = Intent(Intent.ACTION_DIAL).apply {
                    data = Uri.parse("tel:$contact")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
            }
            enableSOSButton()
        }
    }

    private val backgroundLocationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            Log.d(TAG, "Background location permission granted")
        } else {
            Log.w(TAG, "Background location denied; tracking may be less reliable when app is backgrounded")
            Toast.makeText(
                this,
                "Allow 'All the time' location for best SOS reliability in background.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(
                this,
                "Notification permission denied. Foreground tracking notification may not appear.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d(TAG, "onCreate: Initializing app")
        setContentView(R.layout.activity_main)

        initViews()
        initManagers()
        setupClickListeners()
        requestLocationPermissions()
    }

    private fun initViews() {
        statusText = findViewById(R.id.statusText)
        tvLatitude = findViewById(R.id.tvLatitude)
        tvLongitude = findViewById(R.id.tvLongitude)
        tvUserName = findViewById(R.id.tvUserName)
        tvEmergencyContact = findViewById(R.id.tvEmergencyContact)
        btnSOS = findViewById(R.id.btnSOS)
        btnVoiceSOS = findViewById(R.id.btnVoiceSOS)
        btnProfile = findViewById(R.id.btnProfile)
        btnRoute = findViewById(R.id.btnRoute)
        btnStopTracking = findViewById(R.id.btnStopTracking)
        btnImSafe = findViewById(R.id.btnImSafe)
        btnLogout = findViewById(R.id.btnLogout)
    }

    private fun initManagers() {
        sosManager = SOSManager(this)
        sensorHandler = SensorHandler(this)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        Log.d(TAG, "Managers initialized")
    }

    private fun setupClickListeners() {
        btnSOS.setOnClickListener {
            Log.d(TAG, "SOS button clicked")
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            triggerSOS()
        }

        btnVoiceSOS.setOnClickListener {
            Log.d(TAG, "Voice SOS button clicked")
            startVoiceSOS()
        }

        btnProfile.setOnClickListener {
            Log.d(TAG, "Profile button clicked")
            startActivity(Intent(this, ProfileActivity::class.java))
        }

        btnRoute.setOnClickListener {
            Log.d(TAG, "Route button clicked")
            openMapsRoute()
        }

        btnStopTracking.setOnClickListener {
            Log.d(TAG, "Stop tracking button clicked")
            stopTracking()
        }

        btnImSafe.setOnClickListener {
            Log.d(TAG, "I'm Safe button clicked")
            showImSafeDialog()
        }

        btnLogout.setOnClickListener {
            Log.d(TAG, "Logout button clicked")
            logout()
        }
    }

    private fun requestLocationPermissions() {
        val needsPermission = LOCATION_PERMISSIONS.any {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (needsPermission) {
            Log.d(TAG, "Requesting location permissions")
            permissionLauncher.launch(LOCATION_PERMISSIONS)
        } else {
            Log.d(TAG, "Location permissions already granted")
            startLocationUpdates()
            maybeRequestBackgroundLocationPermission()
            maybeRequestNotificationPermission()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        Log.d(TAG, "Starting location updates")

        val locationRequest = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY,
            2500L // ~2.5s batch interval from fused provider
        ).apply {
            setMinUpdateIntervalMillis(1500L)
            setMaxUpdateDelayMillis(5000L)
        }.build()

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { location ->
                    currentLocation = location
                    updateLocationUI(location)
                    Log.d(TAG, "Location updated: lat=${location.latitude}, lng=${location.longitude}, accuracy=${location.accuracy}")

                    // Adaptive streaming cadence:
                    // ForegroundTrackingService handles realtime SOS writes while app is backgrounded.
                    // Activity updates UI only to prevent duplicate writes/sessions.
                    if (isTrackingForSOS && currentSessionId != null) {
                        updateStatus(
                            if (location.accuracy > 50f) "⚠️ GPS weak - foreground service active"
                            else "📡 Foreground tracking active"
                        )
                    }
                }
            }
        }

        fusedLocationClient.requestLocationUpdates(
            locationRequest,
            locationCallback!!,
            Looper.getMainLooper()
        )

        // Get last known location immediately
        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
            location?.let {
                currentLocation = it
                updateLocationUI(it)
                Log.d(TAG, "Initial location: lat=${it.latitude}, lng=${it.longitude}")
            } ?: run {
                Log.w(TAG, "Initial location is null - waiting for updates")
            }
        }
    }

    private fun updateLocationUI(location: Location) {
        runOnUiThread {
            tvLatitude.text = "Lat: ${String.format("%.6f", location.latitude)}"
            tvLongitude.text = "Lng: ${String.format("%.6f", location.longitude)}"
        }
    }

    // ================= SOS FLOW =================

    private fun triggerSOS() {
        Log.d(TAG, "triggerSOS called")

        // Prevent multiple simultaneous SOS triggers
        if (isSOSInProgress) {
            Log.w(TAG, "SOS already in progress - ignoring trigger")
            return
        }
        if (isTrackingForSOS && !currentSessionId.isNullOrBlank()) {
            Log.w(TAG, "Active SOS session already exists: $currentSessionId")
            Toast.makeText(this, "SOS already active. Use 'I'm Safe' to end it.", Toast.LENGTH_LONG).show()
            return
        }
        isSOSInProgress = true

        // CRITICAL: Check if emergency contact is set FIRST
        if (!sosManager.hasEmergencyContact()) {
            Log.e(TAG, "No emergency contact set")
            isSOSInProgress = false
            showNoContactDialog()
            return
        }

        Log.d(TAG, "Emergency contact verified - proceeding with SOS")
        disableSOSButton()
        updateStatus("🚨 SOS Triggered")
        vibrate()

        // Step 1: Verify we have location
        Handler(Looper.getMainLooper()).postDelayed({
            Log.d(TAG, "Step 1: Checking location availability")
            updateStatus("📍 Fetching location...")

            val location = currentLocation
            if (location == null) {
                Log.e(TAG, "Location is null - cannot proceed with SOS")
                Toast.makeText(this, "⚠️ Location unavailable. Please wait for GPS signal.", Toast.LENGTH_LONG).show()
                updateStatus("⚠️ Location unavailable")
                enableSOSButton()
                isSOSInProgress = false
                return@postDelayed
            }

            Log.d(TAG, "Location available: lat=${location.latitude}, lng=${location.longitude}, accuracy=${location.accuracy}")
            updateStatus("📍 Location acquired")

            // Step 2: Create tracking session and upload to Firebase
            Handler(Looper.getMainLooper()).postDelayed({
                Log.d(TAG, "Step 2: Creating Firebase tracking session")
                updateStatus("🔗 Uploading to Firebase...")

                // Create NEW tracking session with session_ prefix
                val sessionId = "session_" + System.currentTimeMillis()
                currentSessionId = sessionId
                lastLocationUpdate = System.currentTimeMillis()
                isTrackingForSOS = true  // Enable continuous location updates to Firebase

                Log.d(TAG, "Session ID created: $sessionId - Tracking STARTED")

                // Start tracking in Firebase with callback
                sosManager.startLiveTracking(sessionId, location, object : SOSManager.FirebaseCallback {
                    override fun onSuccess(trackingUrl: String) {
                        Log.d(TAG, "Firebase upload success: $trackingUrl")
                        runOnUiThread {
                            updateStatus("📩 Opening SMS...")
                        }
                        startForegroundTrackingService(sessionId)
                        maybeGuideBatteryOptimization()

                        // Step 3: Open SMS after successful Firebase upload
                        Handler(Looper.getMainLooper()).postDelayed({
                            val emergencyContact = sosManager.getEmergencyContact()
                            sosManager.openSMS(trackingUrl, emergencyContact)

                            // Step 4: Initiate call after SMS
                            Handler(Looper.getMainLooper()).postDelayed({
                                runOnUiThread {
                                    updateStatus("📞 Calling emergency contact...")
                                }
                                attemptCall()
                            }, 1000)
                        }, 500)
                    }

                    override fun onError(error: String) {
                        Log.e(TAG, "Firebase upload failed: $error")
                        runOnUiThread {
                            updateStatus("⚠️ Upload failed - $error")
                            Toast.makeText(this@MainActivity, "Firebase error: $error", Toast.LENGTH_LONG).show()
                            enableSOSButton()
                            isSOSInProgress = false
                            isTrackingForSOS = false
                            stopForegroundTrackingService()
                        }
                    }
                })
            }, 500)
        }, 500)
    }

    private fun attemptCall() {
        Log.d(TAG, "attemptCall called")
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE)
            == PackageManager.PERMISSION_GRANTED) {
            performCall()
        } else {
            Log.d(TAG, "Requesting call permission")
            callPermissionLauncher.launch(Manifest.permission.CALL_PHONE)
        }
    }

    private fun performCall() {
        Log.d(TAG, "performCall called")
        val emergencyContact = sosManager.getEmergencyContact()
        if (emergencyContact.isNotEmpty()) {
            sosManager.makeCall(emergencyContact)
            updateStatus("✅ SOS Sent Successfully - Live tracking active")
            // Note: isTrackingForSOS remains true for continuous updates
            // User can stop tracking by closing app or after 10-minute auto-timeout
        } else {
            updateStatus("⚠️ No emergency contact")
            showNoContactDialog()
            isTrackingForSOS = false
        }
        enableSOSButton()
        isSOSInProgress = false
    }

    private fun showNoContactDialog() {
        AlertDialog.Builder(this)
            .setTitle("Emergency Contact Required")
            .setMessage("Please set your emergency contact number in the Profile section before using SOS.")
            .setPositiveButton("Go to Profile") { _, _ ->
                startActivity(Intent(this, ProfileActivity::class.java))
            }
            .setNegativeButton("Cancel") { dialog, _ ->
                dialog.dismiss()
                enableSOSButton()
                isSOSInProgress = false
            }
            .setCancelable(false)
            .show()
    }

    private fun disableSOSButton() {
        btnSOS.isEnabled = false
        btnSOS.alpha = 0.6f
        // Show emergency cancel options during active SOS
        btnStopTracking.visibility = android.view.View.VISIBLE
        btnImSafe.visibility = android.view.View.VISIBLE
    }

    private fun enableSOSButton() {
        btnSOS.isEnabled = true
        btnSOS.alpha = 1.0f
        // Hide emergency cancel options when SOS is not active
        btnStopTracking.visibility = android.view.View.GONE
        btnImSafe.visibility = android.view.View.GONE
    }

    private fun showImSafeDialog() {
        AlertDialog.Builder(this)
            .setTitle("Cancel SOS?")
            .setMessage("If you are safe now, this will stop live tracking and close the SOS session.")
            .setPositiveButton("I'm Safe") { _, _ ->
                markUserSafeAndCancelSOS()
            }
            .setNegativeButton("Keep SOS Active", null)
            .show()
    }

    private fun markUserSafeAndCancelSOS() {
        currentSessionId?.let { sessionId ->
            sosManager.endTrackingSession(sessionId)
            sosManager.cancelTrackingTimeout(sessionId)
            stopForegroundTrackingService()
            currentSessionId = null
            isTrackingForSOS = false
            updateStatus("✅ You are marked safe. SOS cancelled.")
            Toast.makeText(this, "✅ SOS cancelled. Tracking stopped.", Toast.LENGTH_LONG).show()
            enableSOSButton()
            Log.d(TAG, "SOS cancelled by user as safe")
        } ?: run {
            Toast.makeText(this, "No active SOS session", Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateStatus(text: String) {
        statusText.text = text
        Log.d(TAG, "Status updated: $text")
    }

    private fun vibrate() {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vibratorManager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(VIBRATOR_SERVICE) as Vibrator
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(500, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(500)
        }
    }

    // ================= VOICE SOS =================

    private fun startVoiceSOS() {
        Log.d(TAG, "startVoiceSOS called")
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Say 'help' or 'save me' to trigger SOS")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        startActivityForResult(intent, VOICE_CODE)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        Log.d(TAG, "onActivityResult: requestCode=$requestCode, resultCode=$resultCode")

        if (requestCode == VOICE_CODE && resultCode == RESULT_OK) {
            val results = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            results?.let { list ->
                val text = list.joinToString(" ").lowercase()
                Log.d(TAG, "Voice recognition result: $text")

                val helpKeywords = listOf("help", "save", "bachao", "sos", "help me", "save me", "emer", "rescue")
                val detected = helpKeywords.any { text.contains(it) }

                if (detected) {
                    Log.d(TAG, "Voice SOS keyword detected: $text")
                    Toast.makeText(this, "🎤 Voice command detected: '$text'", Toast.LENGTH_SHORT).show()
                    triggerSOS()
                } else {
                    Log.w(TAG, "No SOS keyword detected in: $text")
                    Toast.makeText(this, "Command not recognized. Try saying 'help' or 'save me'", Toast.LENGTH_LONG).show()
                }
            }
        } else if (requestCode == VOICE_CODE && resultCode == RESULT_CANCELED) {
            Log.w(TAG, "Voice recognition cancelled")
            Toast.makeText(this, "Voice recognition cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    // ================= ROUTE =================

    private fun openMapsRoute() {
        Log.d(TAG, "openMapsRoute called")
        currentLocation?.let { location ->
            showSafeRouteDialog(location)
        } ?: run {
            Log.e(TAG, "Cannot open route - location not available")
            Toast.makeText(this, "Current location not available", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showSafeRouteDialog(location: Location) {
        val destinationInput = EditText(this).apply {
            hint = "Enter destination (e.g., City Hospital)"
            setPadding(40, 30, 40, 30)
        }

        AlertDialog.Builder(this)
            .setTitle("Find Safer Route")
            .setMessage("Enter destination. We'll open a safer-preference route (main roads, traffic-aware).")
            .setView(destinationInput)
            .setPositiveButton("Find Route") { _, _ ->
                val destination = destinationInput.text.toString().trim()
                if (destination.isBlank()) {
                    Toast.makeText(this, "Please enter a destination", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                openSaferRouteInMaps(location, destination)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openSaferRouteInMaps(origin: Location, destination: String) {
        val encodedDestination = Uri.encode(destination)
        val localRouteUiUri = Uri.parse(
            "$SAFE_ROUTE_API_BASE/safe-route.html" +
                "?fromLat=${origin.latitude}" +
                "&fromLng=${origin.longitude}" +
                "&to=$encodedDestination" +
                "&apiBase=${Uri.encode(SAFE_ROUTE_API_BASE)}"
        )
        val hostedRouteUiUri = Uri.parse(
            "$SAFE_ROUTE_PAGE_FALLBACK" +
                "?fromLat=${origin.latitude}" +
                "&fromLng=${origin.longitude}" +
                "&to=$encodedDestination" +
                "&apiBase=${Uri.encode(SAFE_ROUTE_API_BASE)}"
        )

        val safetyHint = getSafetyHint()
        Toast.makeText(this, "Opening safe-route dashboard ($safetyHint)", Toast.LENGTH_LONG).show()
        updateStatus("🛡️ Safe route dashboard opened")

        try {
            startActivity(Intent(Intent.ACTION_VIEW, localRouteUiUri))
        } catch (e: Exception) {
            Log.e(TAG, "Local safe-route UI open failed: ${e.message}", e)
            Toast.makeText(this, "Local route UI unavailable, opening hosted view", Toast.LENGTH_SHORT).show()
            startActivity(Intent(Intent.ACTION_VIEW, hostedRouteUiUri))
        }
    }

    private fun getSafetyHint(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return if (hour in 20..23 || hour in 0..5) {
            "night mode (prefer major roads and active areas)"
        } else {
            "day mode (traffic-aware route preference)"
        }
    }

    // ================= STOP TRACKING =================

    private fun stopTracking() {
        Log.d(TAG, "stopTracking called")
        currentSessionId?.let { sessionId ->
            sosManager.endTrackingSession(sessionId)
            sosManager.cancelTrackingTimeout(sessionId)
            stopForegroundTrackingService()
            currentSessionId = null
            isTrackingForSOS = false
            Log.d(TAG, "Tracking manually stopped: $sessionId")
            Toast.makeText(this, "⏹️ Tracking stopped", Toast.LENGTH_SHORT).show()
            updateStatus("✅ Tracking stopped by user")
            enableSOSButton()
        } ?: run {
            Log.w(TAG, "stopTracking called but no active session")
            stopForegroundTrackingService()
            Toast.makeText(this, "No active tracking session", Toast.LENGTH_SHORT).show()
        }
    }

    private fun logout() {
        Log.d(TAG, "logout called")

        // Stop any active tracking session
        currentSessionId?.let { sessionId ->
            sosManager.endTrackingSession(sessionId)
            sosManager.cancelTrackingTimeout(sessionId)
            stopForegroundTrackingService()
            Log.d(TAG, "Tracking session ended during logout: $sessionId")
        }

        // Clear Firebase auth
        FirebaseAuth.getInstance().signOut()
        Log.d(TAG, "Firebase auth signed out")

        // Clear shared preferences
        val prefs = getSharedPreferences(SOSManager.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
        Log.d(TAG, "SharedPreferences cleared")

        Toast.makeText(this, "✅ Logged out", Toast.LENGTH_SHORT).show()

        // Redirect to login screen
        startActivity(Intent(this, LoginActivity::class.java))
        finish()
        Log.d(TAG, "Redirected to LoginActivity")
    }

    // ================= PROFILE =================

    private fun updateProfileUI() {
        val name = sosManager.getName()
        val number = sosManager.getEmergencyContact()

        tvUserName.text = name
        tvEmergencyContact.text = if (number.isNotEmpty()) {
            "Emergency: $number"
        } else {
            "Tap Profile to set contact"
        }
        Log.d(TAG, "Profile UI updated: name=$name, contact=${if (number.isNotEmpty()) number else "not set"}")
    }

    // ================= LIFECYCLE =================

    override fun onResume() {
        super.onResume()
        Log.d(TAG, "onResume")
        updateProfileUI()
        sensorHandler.start()

        sensorHandler.onShake = {
            Log.d(TAG, "Shake detected!")
            runOnUiThread {
                Toast.makeText(this, "📳 Shake detected! Triggering SOS...", Toast.LENGTH_SHORT).show()
                triggerSOS()
            }
        }
    }

    override fun onPause() {
        super.onPause()
        Log.d(TAG, "onPause")
        sensorHandler.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "onDestroy")
        // Do not force-end SOS session here. onDestroy can happen unexpectedly
        // (memory pressure / task switch), and timeout/manual stop handles closure.
        locationCallback?.let { callback ->
            fusedLocationClient.removeLocationUpdates(callback)
        }
        locationCallback = null
    }

    private fun startForegroundTrackingService(sessionId: String) {
        if (sessionId.isBlank()) return
        val serviceIntent = ForegroundTrackingService.buildStartIntent(this, sessionId)
        ContextCompat.startForegroundService(this, serviceIntent)
        Log.d(TAG, "Foreground tracking service start requested for $sessionId")
    }

    private fun stopForegroundTrackingService() {
        val stopIntent = ForegroundTrackingService.buildStopIntent(this)
        startService(stopIntent)
        Log.d(TAG, "Foreground tracking service stop requested")
    }

    private fun maybeRequestBackgroundLocationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val fineGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val backgroundGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (fineGranted && !backgroundGranted) {
            backgroundLocationPermissionLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
    }

    private fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun maybeGuideBatteryOptimization() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        val packageName = packageName
        if (powerManager.isIgnoringBatteryOptimizations(packageName)) return
        AlertDialog.Builder(this)
            .setTitle("Improve SOS reliability")
            .setMessage("Allow battery optimization exception for continuous background SOS tracking.")
            .setPositiveButton("Open Settings") { _, _ ->
                try {
                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    startActivity(intent)
                } catch (e: Exception) {
                    Log.w(TAG, "Could not open battery optimization settings: ${e.message}")
                }
            }
            .setNegativeButton("Later", null)
            .show()
    }
}
