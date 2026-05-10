package com.safety.she

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.util.Patterns
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.AuthResult
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue

class RegisterActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "RegisterActivity"
        private const val PREFS_NAME = "SOS_PREFS"
        private const val KEY_LOGGED_IN = "is_logged_in"
        private const val KEY_USER_EMAIL = "user_email"
        private const val KEY_NAME = "user_name"
        private const val KEY_USER_PHONE = "user_phone"
        private const val KEY_EMERGENCY = "emergency_contact"
    }

    private lateinit var etName: EditText
    private lateinit var etEmail: EditText
    private lateinit var etPassword: EditText
    private lateinit var etConfirmPassword: EditText
    private lateinit var etPhone: EditText
    private lateinit var btnRegister: Button
    private lateinit var tvTitle: TextView
    private lateinit var auth: FirebaseAuth
    private lateinit var database: FirebaseDatabase

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d(TAG, "onCreate: Initializing RegisterActivity")

        try {
            setContentView(R.layout.register_activity)

            // Initialize Firebase
            auth = FirebaseAuth.getInstance()
            database = FirebaseDatabase.getInstance()
            Log.d(TAG, "FirebaseAuth and Database initialized")

            initViews()
            Log.d(TAG, "Views initialized")

            setupClickListeners()
            Log.d(TAG, "Click listeners setup complete")

            Log.d(TAG, "RegisterActivity initialized successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Error in onCreate: ${e.message}", e)
            Toast.makeText(this, "Error initializing app: ${e.message}", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    private fun initViews() {
        Log.d(TAG, "initViews: Starting to find views")

        etName = findViewById(R.id.etName)
        etEmail = findViewById(R.id.etEmail)
        etPassword = findViewById(R.id.etPassword)
        etConfirmPassword = findViewById(R.id.etConfirmPassword)
        etPhone = findViewById(R.id.etPhone)
        btnRegister = findViewById(R.id.btnRegister)
        tvTitle = findViewById(R.id.tvTitle)

        Log.d(TAG, "initViews: All views found successfully")
    }

    private fun setupClickListeners() {
        btnRegister.setOnClickListener {
            Log.d(TAG, "Register button clicked")
            val name = etName.text.toString().trim()
            val email = etEmail.text.toString().trim()
            val password = etPassword.text.toString().trim()
            val confirmPassword = etConfirmPassword.text.toString().trim()
            val phone = etPhone.text.toString().trim()
            registerUser(name, email, password, confirmPassword, phone)
        }

        // Back button
        tvTitle.setOnClickListener {
            finish()
        }
    }

    private fun registerUser(
        name: String,
        email: String,
        password: String,
        confirmPassword: String,
        phone: String
    ) {
        Log.d(TAG, "registerUser called with: name=$name, email=$email, phone=$phone")

        // STEP 0: Check Firebase configuration
        try {
            val apps = com.google.firebase.FirebaseApp.getApps(this)
            Log.d(TAG, "Firebase apps initialized: ${apps.size}")
            for (app in apps) {
                Log.d(TAG, "  - App: ${app.name}, Project: ${app.options.projectId}")
            }

            if (apps.isEmpty()) {
                Log.e(TAG, "No Firebase apps initialized!")
                Toast.makeText(
                    this,
                    "Firebase not configured. Please check app configuration.",
                    Toast.LENGTH_LONG
                ).show()
                return
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking Firebase apps: ${e.message}", e)
            Toast.makeText(this, "Firebase configuration error: ${e.message}", Toast.LENGTH_LONG).show()
            return
        }

        // STEP 1: Validate all fields BEFORE calling Firebase

        // Validate name
        if (name.isEmpty()) {
            etName.error = "Name is required"
            etName.requestFocus()
            Log.w(TAG, "Registration validation failed: name empty")
            return
        }

        // Validate email
        if (email.isEmpty()) {
            etEmail.error = "Email is required"
            etEmail.requestFocus()
            Log.w(TAG, "Registration validation failed: email empty")
            return
        }

        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            etEmail.error = "Invalid email format"
            etEmail.requestFocus()
            Log.w(TAG, "Registration validation failed: invalid email format")
            return
        }

        // Validate phone
        if (phone.isEmpty()) {
            etPhone.error = "Phone number is required"
            etPhone.requestFocus()
            Log.w(TAG, "Registration validation failed: phone empty")
            return
        }

        if (phone.length < 7) {
            etPhone.error = "Enter valid phone number (min 7 digits)"
            etPhone.requestFocus()
            Log.w(TAG, "Registration validation failed: phone too short (${phone.length} chars)")
            return
        }

        // Validate password
        if (password.isEmpty()) {
            etPassword.error = "Password is required"
            etPassword.requestFocus()
            Log.w(TAG, "Registration validation failed: password empty")
            return
        }

        if (password.length < 6) {
            etPassword.error = "Password must be at least 6 characters"
            etPassword.requestFocus()
            Log.w(TAG, "Registration validation failed: password too short (${password.length} chars)")
            return
        }

        // Validate confirm password
        if (confirmPassword.isEmpty()) {
            etConfirmPassword.error = "Please confirm your password"
            etConfirmPassword.requestFocus()
            Log.w(TAG, "Registration validation failed: confirm password empty")
            return
        }

        if (password != confirmPassword) {
            etConfirmPassword.error = "Passwords do not match"
            etConfirmPassword.requestFocus()
            Log.w(TAG, "Registration validation failed: passwords do not match")
            return
        }

        Log.d(TAG, "All validations passed, attempting Firebase registration")
        updateStatus("Creating Account...")
        btnRegister.isEnabled = false // Prevent double registration

        // STEP 2: Firebase Auth Registration
        Log.d(TAG, "Calling createUserWithEmailAndPassword for: $email")

        auth.createUserWithEmailAndPassword(email, password)
            .addOnCompleteListener(this) { task ->
                Log.d(TAG, "Firebase registration task completed: isSuccessful=${task.isSuccessful}")

                if (task.isSuccessful) {
                    handleRegistrationSuccess(task, name, email, phone)
                } else {
                    handleRegistrationFailure(task.exception)
                }
            }
    }

    private fun handleRegistrationSuccess(
        task: Task<AuthResult>,
        name: String,
        email: String,
        phone: String
    ) {
        try {
            val user = auth.currentUser
            val userId = user?.uid ?: "unknown"
            val userEmail = user?.email ?: email

            Log.d(TAG, "Firebase registration SUCCESS - user: $userId, email: $userEmail")

            // Save user profile to Firebase Realtime Database
            saveToFirebaseDatabase(userId, name, email, phone)

            // Save profile locally in SharedPreferences
            saveProfileLocally(name, phone, email)

            Log.d(TAG, "User profile saved successfully")

            Toast.makeText(this, "✅ Registration Successful!", Toast.LENGTH_LONG).show()

            // Redirect to MainActivity
            val intent = Intent(this, MainActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()

        } catch (e: Exception) {
            Log.e(TAG, "Error after Firebase success: ${e.message}", e)
            updateStatus("Registration Failed")
            Toast.makeText(
                this,
                "⚠️ Account created but profile save failed: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
            btnRegister.isEnabled = true
        }
    }

    private fun saveToFirebaseDatabase(userId: String, name: String, email: String, phone: String) {
        Log.d(TAG, "Saving user profile to Firebase Realtime Database: users/$userId")

        val userRef = database.getReference("users").child(userId)

        val userData = mapOf(
            "name" to name,
            "email" to email,
            "phone" to phone,
            "createdAt" to ServerValue.TIMESTAMP,
            "emergency_contact" to "",
            "isLoggedIn" to true
        )

        userRef.setValue(userData)
            .addOnSuccessListener {
                Log.d(TAG, "User data saved to Realtime Database successfully")
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "Failed to save user data to Realtime Database: ${e.message}", e)
            }
    }

    private fun saveProfileLocally(name: String, phone: String, email: String) {
        Log.d(TAG, "saveProfileLocally called: name=$name, phone=$phone, email=$email")

        try {
            // Save to SOSManager prefs for profile data
            val sosPrefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val editor = sosPrefs.edit()

            editor.putString(KEY_NAME, name)
            editor.putString(KEY_USER_PHONE, phone)
            editor.putString(KEY_EMERGENCY, "") // Empty by default, user must set in Profile
            editor.putBoolean(KEY_LOGGED_IN, true)
            editor.putString(KEY_USER_EMAIL, email)

            editor.apply()

            // Verify the data was saved
            val savedName = sosPrefs.getString(KEY_NAME, null)
            val savedPhone = sosPrefs.getString(KEY_USER_PHONE, null)
            Log.d(TAG, "Verification - Saved name: $savedName, Saved phone: $savedPhone")

            Log.d(TAG, "Local profile saved successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Exception in saveProfileLocally: ${e.message}", e)
            throw e
        }
    }

    private fun handleRegistrationFailure(exception: Exception?) {
        val errorMessage = getReadableErrorMessage(exception)

        Log.e(TAG, "Firebase registration FAILED: $errorMessage", exception)
        updateStatus("Registration Failed")
        Toast.makeText(this, errorMessage, Toast.LENGTH_LONG).show()
        btnRegister.isEnabled = true
    }

    private fun getReadableErrorMessage(exception: Exception?): String {
        if (exception == null) {
            return "❌ Registration failed: Unknown error"
        }

        return when (exception) {
            is FirebaseAuthWeakPasswordException -> {
                "❌ Password is too weak. Use at least 6 characters."
            }
            is FirebaseAuthInvalidCredentialsException -> {
                "❌ Invalid email or password format."
            }
            is FirebaseAuthUserCollisionException -> {
                "❌ An account with this email already exists."
            }
            is com.google.firebase.FirebaseNetworkException -> {
                "❌ No internet connection. Please check your network."
            }
            is com.google.firebase.FirebaseTooManyRequestsException -> {
                "❌ Too many attempts. Please try again later."
            }
            else -> {
                // Show actual error message for debugging
                val message = exception.message ?: "Unknown error"
                Log.e(TAG, "Raw error message: $message")
                if (message.contains("CONFIGURATION_NOT_FOUND", ignoreCase = true)) {
                    "❌ Registration failed: Firebase app config mismatch. Verify app ID/package in Firebase and replace app/google-services.json."
                } else {
                    "❌ Registration failed: $message"
                }
            }
        }
    }

    private fun updateStatus(text: String) {
        tvTitle.text = text
    }
}
