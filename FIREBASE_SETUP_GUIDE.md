# SHE App - Firebase Configuration Fix

## Problem
Registration shows: "CONFIGURATION_NOT_FOUND" error

## Root Cause
The Google Services plugin isn't properly generating Firebase configuration files during build, OR the Firebase SDK cannot find its configuration at runtime.

## Fixes Applied

### 1. Updated build.gradle (Project)
```gradle
buildscript {
    dependencies {
        classpath 'com.google.gms:google-services:4.4.2'
    }
}
```

### 2. Updated build.gradle (App)
```gradle
plugins {
    id 'com.google.gms.google-services'
}

dependencies {
    implementation platform('com.google.firebase:firebase-bom:33.1.2')
    implementation 'com.google.firebase:firebase-auth'
    implementation 'com.google.firebase:firebase-database'
}
```

### 3. Added SHEApplication.kt
Custom Application class that initializes Firebase on app startup.

### 4. Updated AndroidManifest.xml
```xml
<application
    android:name=".SHEApplication"
    ...
```

---

## ADDITIONAL STEPS TO COMPLETE THE FIX

### Step 1: Generate SHA Keys

Open PowerShell in the project directory and run:

```powershell
cd C:\Users\Win\Downloads\SHE1\SheAI+
.\gradlew signingReport
```

Look for output like:
```
Variant: debug
Config: debug
Store: debug
Hash: SHA1
Certificate: 97:48:8F:AD:...
```

Copy BOTH the **SHA1** and **SHA256** certificate fingerprints.

### Step 2: Add SHA Keys to Firebase Console

1. Go to https://console.firebase.google.com/project/sheai-60044/settings/general/android:com.safety.she

2. Scroll to "SHA certificate fingerprints"

3. Click "Add fingerprint"

4. Paste the SHA1 hash and save

5. Click "Add fingerprint" again

6. Paste the SHA256 hash and save

### Step 3: Download Updated google-services.json

1. After adding SHA keys, go to Firebase Console
2. Navigate to Project Settings > Your apps > com.safety.she
3. Download the updated `google-services.json`
4. Replace the existing file at: `app/google-services.json`

### Step 4: Clean and Rebuild

In Android Studio:

1. **Build** > **Clean Project**
2. **Build** > **Rebuild Project**
3. **Build** > **Make Project**

### Step 5: Uninstall Old App

On your device/emulator:
- Uninstall the existing SHE app
- This clears any cached configuration

### Step 6: Run Fresh APK

1. Install the newly built APK
2. Open the app
3. Try registration again

---

## Verification Checklist

- [ ] google-services.json exists at `app/google-services.json`
- [ ] package_name in google-services.json is `com.safety.she`
- [ ] project_id in google-services.json is `sheai-60044`
- [ ] SHA1 fingerprint added to Firebase Console
- [ ] SHA256 fingerprint added to Firebase Console
- [ ] Updated google-services.json downloaded and replaced
- [ ] Project cleaned and rebuilt
- [ ] Old app uninstalled from device
- [ ] Fresh APK installed

---

## Expected Result After Fix

1. User opens app → LoginActivity appears
2. User clicks "Create Account" → RegisterActivity opens
3. User enters: name, email, phone, password, confirm password
4. Clicks "Register"
5. Firebase Authentication creates user account
6. User profile saved to Realtime Database
7. Profile saved to SharedPreferences
8. Toast: "Registration Successful!"
9. Redirected to MainActivity
10. User can now use SOS features

---

## If Still Failing

Check LogCat for these specific errors:

```
D/RegisterActivity: Firebase apps initialized: 1
D/RegisterActivity: - App: SheAI+, Project: sheai-60044
```

If you see "Firebase apps initialized: 0", the configuration is still not being loaded.

Try:
1. Delete `app/google-services.json`
2. Re-download from Firebase Console
3. Place in `app/` folder
4. Sync Gradle
5. Clean & Rebuild
6. Uninstall & reinstall app

---

## Firebase Console Configuration

Verify these are enabled:

1. **Authentication** > **Sign-in method** > **Email/Password** = ENABLED

2. **Realtime Database** > **Rules** = 
   ```json
   {
     "rules": {
       "tracking": { "$sessionId": { ".read": true, ".write": true } },
       "users": { "$uid": { ".read": "$uid === auth.uid", ".write": "$uid === auth.uid" } }
     }
   }
   ```
