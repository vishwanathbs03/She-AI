# SHE - Smart Human Emergency

A hackathon-ready Android safety application with intelligent emergency features.

## Features Explained

### 1. SOS Button
**Real Implementation**
- Uses `FusedLocationProviderClient` to get real-time GPS coordinates
- Generates Google Maps link with lat/long
- Opens SMS app via `ACTION_SENDTO` with pre-filled emergency message

**Code Flow:**
```
btnSOS click → fetchLocationAndSendSOS() → getCurrentLocation() → sendSOSWithLocation()
→ openSMSApp() with "smsto:" URI
```

### 2. Voice Triggered SOS
**Real Implementation**
- Uses `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` (device's built-in speech recognition)
- Detects keywords: "help", "save me", "emergency", "bachao", "save", "sos"
- Triggers SOS automatically when keyword detected

**Note:** Uses Android's built-in speech-to-text, NOT `SpeechRecognizer` API

### 3. Real-Time Location Sharing
**Real Implementation**
- Every SOS trigger fetches fresh GPS location via FusedLocationProviderClient
- Location is real-time and accurate (high accuracy priority)
- Falls back to "Location unavailable" if GPS fails

### 4. Camera Auto Capture
**Real Implementation**
- Uses `MediaStore.ACTION_IMAGE_CAPTURE` intent to open camera
- Saves image to app-specific external storage
- Displays captured image in CardView on UI
- **Simulated:** Toast message says "Image sent to emergency contact" (actual upload would require backend)

### 5. User Profile System
**Real Implementation**
- Uses `SharedPreferences` for local storage
- Stores: Name, Phone Number, Emergency Contact
- Profile data persists across app restarts
- Emergency contact used as default SMS recipient

### 6. AI-Based Safe Route Suggestion
**Simulated AI Features:**
- Opens Google Maps with walking directions to nearest Police Station
- Uses `google.navigation:` URI scheme for navigation intent
- Falls back to browser Google Maps if app not installed

**Simulated Parts:**
- "AI suggests" is actually Google Maps routing
- Real AI would analyze crime data, crowd density, lighting conditions
- Could integrate with city safety databases for intelligent routing

### 7. Shake Detection
**Real Implementation**
- Uses `SensorManager` with `TYPE_ACCELEROMETER`
- Calculates acceleration magnitude: `√(x² + y² + z²) - gravity`
- Triggers SOS when acceleration > 15 m/s² (strong shake)
- 3-second cooldown prevents spam triggers

### 8. Attractive UI Design
**Implementation:**
- ConstraintLayout for responsive design
- Material Design components (CardView, TextInputLayout)
- Custom drawable selectors for button states
- Pink/Purple theme with high contrast SOS button

### 9. Permissions Handling
**Implementation:**
- Runtime permission requests using `ActivityResultContracts`
- Graceful degradation when permissions denied
- Permission bundle for location, camera, microphone

### 10. SMS System
**Real Implementation:**
- Uses `Intent.ACTION_SENDTO` with `smsto:` URI scheme
- Pre-fills message body with emergency text + location link
- Falls back to Toast if no SMS app available

**NOT using SmsManager** (which requires SEND_SMS permission and manual sending)

## Real vs Simulated AI

| Feature | Type | Explanation |
|---------|------|-------------|
| GPS Location | REAL | FusedLocationProviderClient gets actual GPS |
| Voice Recognition | REAL | Android's RecognizerIntent (Google Speech) |
| Camera Capture | REAL | Standard Camera Intent |
| Shake Detection | REAL | Accelerometer sensor |
| Safe Route | SIMULATED | Google Maps navigation (real maps, not AI) |
| Image Send | SIMULATED | Shows toast, no actual backend |

## Smart City Scale Potential

This app can scale into a comprehensive smart city safety system:

```
┌─────────────────────────────────────────────────────────────┐
│                    SMART CITY SAFETY LAYER                  │
├─────────────────────────────────────────────────────────────┤
│                                                             │
│   ┌──────────┐    ┌──────────┐    ┌──────────┐            │
│   │  SHE App │───▶│ City API │───▶│  Police  │            │
│   │ (Mobile) │    │ (Backend)│    │  Control │            │
│   └──────────┘    └──────────┘    └──────────┘            │
│        │               │                                    │
│        ▼               ▼                                    │
│   ┌──────────┐    ┌──────────┐                            │
│   │  Camera  │    │  Crime   │                            │
│   │  Stream  │    │  Heatmap │                            │
│   └──────────┘    └──────────┘                            │
│                                                             │
│   REAL AI FEATURES FOR SCALING:                            │
│   • Real-time crime data analysis                          │
│   • Crowd density monitoring via camera                     │
│   • Safe zone mapping with time-of-day factors             │
│   • Emergency vehicle pre-emption                          │
│   • Social graph for witness alerts                        │
│   • Predictive patrol routing                              │
│                                                             │
└─────────────────────────────────────────────────────────────┘
```

## Build Instructions

1. Open project in Android Studio
2. Sync Gradle
3. Build and run on device/emulator

```bash
# Or via command line
./gradlew assembleDebug
```

## File Structure

```
app/src/main/
├── AndroidManifest.xml
├── java/com/safety/she/
│   ├── MainActivity.java      # SOS + Voice + Shake
│   └── ProfileActivity.java  # User profile management
└── res/
    ├── layout/
    │   ├── activity_main.xml  # Main UI
    │   └── profile_layout.xml # Profile form
    ├── drawable/              # Button selectors
    ├── values/                # Colors, strings, themes
    └── xml/                   # FileProvider paths
```

## Tech Stack

- **Language:** Java
- **Min SDK:** 24
- **Target SDK:** 34
- **Location:** Google Play Services Location 21.1.0
- **UI:** Material Components, ConstraintLayout, CardView
- **Architecture:** Single Activity + Profile Activity
