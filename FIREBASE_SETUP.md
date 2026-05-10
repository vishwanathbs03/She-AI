# Firebase Setup Guide for SHE App

## Current Firebase Configuration

**Project ID:** sheai-60044
**Database URL:** https://sheai-60044.firebaseio.com
**Hosting URL:** https://sheai-60044.web.app

## Step 1: Firebase Realtime Database Rules

Go to Firebase Console → Realtime Database → Rules

**Replace existing rules with:**

```json
{
  "rules": {
    ".read": true,
    ".write": true
  }
}
```

> ⚠️ **IMPORTANT:** These are permissive rules for testing only. For production, implement proper authentication.

## Step 2: Verify google-services.json

Ensure `app/google-services.json` exists and contains:

```json
{
  "project_info": {
    "project_number": "1023501971735",
    "project_id": "sheai-60044"
  },
  "client": [{
    "client_info": {
      "package_name": "com.safety.she"
    }
  }]
}
```

✅ Your file already has this - no changes needed!

## Step 3: Deploy track.html to Firebase Hosting

```bash
# Install Firebase CLI if not installed
npm install -g firebase-tools

# Login to Firebase
firebase login

# Initialize Firebase in project
cd C:\Users\Win\Downloads\SHE1\SheAI+
firebase init hosting

# Select options:
# - Use existing project: sheai-60044
# - Public directory: public
# - Single-page app: No
# - Overwrites: No

# Deploy
firebase deploy --only hosting
```

## Step 4: Test the Complete Flow

### 4.1 Build and Install App

```bash
# In Android Studio:
# 1. Build → Build APK(s)
# 2. Run on device/emulator
```

### 4.2 Test SOS Flow

1. Open app
2. Go to Profile → Set name and emergency contact (e.g., your phone)
3. Go back to main screen
4. Tap SOS button
5. Watch for Toast messages:
   - "📍 Uploading location to Firebase..."
   - "✅ Location uploaded to Firebase"
6. SMS app should open with tracking link
7. Click the tracking link or copy it

### 4.3 Verify Firebase Data

Go to Firebase Console → Realtime Database → Data

You should see:

```
tracking/
  └── session_1234567890/
      ├── lat: 12.971599
      ├── lng: 77.594566
      ├── time: 1714567890123
      ├── accuracy: 10.5
      ├── active: true
      └── name: "John Doe"
```

### 4.4 Test Tracking Page

1. Open the tracking link from SMS
2. Should show:
   - "SOS ALERT" banner (if active)
   - User name
   - GPS coordinates
   - Google Map with location marker
   - "LIVE TRACKING ACTIVE" status

## Debug Checklist

### If database shows `null`:

1. **Check Database Rules**
   - Go to Firebase Console → Realtime Database → Rules
   - Ensure `.read` and `.write` are `true`

2. **Check App Logs**
   - Run `adb logcat | grep -E "SOSManager|MainActivity"`
   - Look for "Firebase upload SUCCESS" or error messages

3. **Check Internet Connection**
   - App needs internet for Firebase
   - Check device has data/WiFi

4. **Check Location Permissions**
   - App needs location for GPS
   - Grant "Allow all the time" or "Allow while using"

5. **Verify google-services.json**
   - Must be in `app/google-services.json`
   - Package name must match: `com.safety.she`

### If tracking page shows wrong location:

1. **Clear browser cache**
2. **Check session ID in URL matches Firebase data**
3. **Verify Firebase data has correct lat/lng values**
4. **Refresh tracking page**

## Expected Toast Messages (in order)

When SOS is triggered:

```
1. 🚨 SOS Triggered (status text)
2. 📍 Fetching location... (status text)
3. 📍 Location acquired (status text)
4. 🔗 Uploading to Firebase... (status text)
5. 📍 Uploading location to Firebase... (Toast)
6. ✅ Location uploaded to Firebase (Toast)
7. 📩 Opening SMS... (status text)
8. 📞 Calling emergency contact... (status text)
9. ✅ SOS Sent Successfully (status text)
```

## Common Issues and Fixes

### Issue: "Firebase upload failed: Permission denied"
**Fix:** Update database rules to allow writes

### Issue: "Location unavailable"
**Fix:** 
- Go outside for GPS signal
- Enable Location on device
- Grant location permissions

### Issue: SMS doesn't open
**Fix:** Ensure default SMS app is set on device

### Issue: Call doesn't initiate
**Fix:** Grant CALL_PHONE permission when prompted

## Firebase Console URLs

- **Project Console:** https://console.firebase.google.com/project/sheai-60044
- **Realtime Database:** https://console.firebase.google.com/project/sheai-60044/database
- **Hosting:** https://console.firebase.google.com/project/sheai-60044/hosting
