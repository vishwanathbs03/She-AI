package com.safety.she

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth

class LoginActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "LoginActivity"
        private const val PREFS_NAME = "SOS_PREFS"
        private const val KEY_LOGGED_IN = "is_logged_in"
        private const val KEY_USER_EMAIL = "user_email"
    }

    private lateinit var etEmail: EditText
    private lateinit var etPassword: EditText
    private lateinit var btnLogin: Button
    private lateinit var btnRegister: Button
    private lateinit var tvTitle: TextView
    private lateinit var auth: FirebaseAuth

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d(TAG, "onCreate: Initializing LoginActivity")
        auth = FirebaseAuth.getInstance()

        // Check if already logged in
        if (isLoggedIn() && auth.currentUser != null) {
            Log.d(TAG, "User already logged in - redirecting to MainActivity")
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.login_activity)

        initViews()
        setupClickListeners()
    }

    private fun initViews() {
        etEmail = findViewById(R.id.etEmail)
        etPassword = findViewById(R.id.etPassword)
        btnLogin = findViewById(R.id.btnLogin)
        btnRegister = findViewById(R.id.btnRegister)
        tvTitle = findViewById(R.id.tvTitle)
    }

    private fun setupClickListeners() {
        btnLogin.setOnClickListener {
            Log.d(TAG, "Login button clicked")
            val email = etEmail.text.toString().trim()
            val password = etPassword.text.toString().trim()
            loginUser(email, password)
        }

        btnRegister.setOnClickListener {
            Log.d(TAG, "Register button clicked")
            startActivity(Intent(this, RegisterActivity::class.java))
        }
    }

    private fun loginUser(email: String, password: String) {
        // Validate inputs
        if (email.isEmpty()) {
            etEmail.error = "Email is required"
            etEmail.requestFocus()
            Log.w(TAG, "Login failed: email empty")
            return
        }

        if (password.isEmpty()) {
            etPassword.error = "Password is required"
            etPassword.requestFocus()
            Log.w(TAG, "Login failed: password empty")
            return
        }

        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            etEmail.error = "Invalid email format"
            etEmail.requestFocus()
            Log.w(TAG, "Login failed: invalid email format")
            return
        }

        Log.d(TAG, "Attempting login for: $email")
        updateStatus("Logging in...")

        auth.signInWithEmailAndPassword(email, password)
            .addOnCompleteListener(this) { task ->
                if (task.isSuccessful) {
                    Log.d(TAG, "Firebase login SUCCESS - user: ${auth.currentUser?.uid}")
                    saveLoginState(email)
                    Toast.makeText(this, "✅ Login Successful!", Toast.LENGTH_SHORT).show()
                    startActivity(Intent(this, MainActivity::class.java))
                    finish()
                } else {
                    val error = task.exception?.message ?: "Unknown error"
                    Log.e(TAG, "Firebase login FAILED: $error")
                    updateStatus("Login Failed")
                    Toast.makeText(this, "❌ Login Failed: $error", Toast.LENGTH_LONG).show()
                }
            }
    }

    private fun saveLoginState(email: String) {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_LOGGED_IN, true)
            .putString(KEY_USER_EMAIL, email)
            .apply()
        Log.d(TAG, "Login state saved for: $email")
    }

    private fun isLoggedIn(): Boolean {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_LOGGED_IN, false)
    }

    private fun updateStatus(text: String) {
        tvTitle.text = text
    }

    override fun onStart() {
        super.onStart()
        // Check if user is already signed in
        val currentUser = auth.currentUser
        if (currentUser != null && isLoggedIn()) {
            Log.d(TAG, "User already signed in: ${currentUser.email}")
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }
    }
}
