package com.safety.she

import android.app.Application
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.database.FirebaseDatabase

class SHEApplication : Application() {

    companion object {
        private const val TAG = "SHEApplication"
    }

    override fun onCreate() {
        super.onCreate()

        try {
            // Initialize Firebase
            val firebaseApp = FirebaseApp.initializeApp(this)

            if (firebaseApp != null) {
                Log.d(TAG, "✅ Firebase initialized successfully")
                Log.d(TAG, "App ID: ${firebaseApp.options.applicationId}")
                Log.d(TAG, "Project ID: ${firebaseApp.options.projectId}")

                // Enable persistence for Realtime Database
                val database = FirebaseDatabase.getInstance(firebaseApp)
                database.setPersistenceEnabled(true)
                Log.d(TAG, "✅ Firebase Database persistence enabled")
            } else {
                Log.e(TAG, "❌ Firebase initialization returned null")
            }

        } catch (e: Exception) {
            Log.e(TAG, "❌ Firebase initialization failed: ${e.message}", e)
        }
    }
}
