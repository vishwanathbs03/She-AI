package com.safety.she

import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class ProfileActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "ProfileActivity"
    }

    private lateinit var etName: EditText
    private lateinit var etPhone: EditText
    private lateinit var etEmergencyContact: EditText
    private lateinit var btnSave: Button
    private lateinit var sosManager: SOSManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d(TAG, "onCreate: Initializing ProfileActivity")
        setContentView(R.layout.profile_activity)

        sosManager = SOSManager(this)

        // Initialize views - MUST match profile_activity.xml
        etName = findViewById(R.id.etName)
        etPhone = findViewById(R.id.etPhone)
        etEmergencyContact = findViewById(R.id.etEmergencyContact)
        btnSave = findViewById(R.id.btnSave)

        // Load existing data
        val existingName = sosManager.getName()
        val existingPhone = sosManager.getUserPhone()
        val existingContact = sosManager.getEmergencyContact()

        etName.setText(existingName)
        etPhone.setText(existingPhone)
        etEmergencyContact.setText(existingContact)

        Log.d(TAG, "Loaded existing profile: name=$existingName, phone=$existingPhone, contact=$existingContact")

        btnSave.setOnClickListener {
            Log.d(TAG, "Save button clicked")

            val name = etName.text.toString().trim()
            val phone = etPhone.text.toString().trim()
            val emergencyContact = etEmergencyContact.text.toString().trim()

            // Validate name
            if (name.isEmpty()) {
                Log.w(TAG, "Save failed: name is empty")
                etName.error = "Name is required"
                etName.requestFocus()
                Toast.makeText(this, "⚠️ Enter your name", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Validate phone
            if (phone.length < 7) {
                Log.w(TAG, "Save failed: phone too short (${phone.length} chars)")
                etPhone.error = "Enter valid phone number"
                etPhone.requestFocus()
                Toast.makeText(this, "⚠️ Enter valid phone number", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Validate emergency contact
            if (emergencyContact.length < 7) {
                Log.w(TAG, "Save failed: emergency contact too short (${emergencyContact.length} chars)")
                etEmergencyContact.error = "Enter valid emergency contact"
                etEmergencyContact.requestFocus()
                Toast.makeText(this, "⚠️ Enter valid emergency contact number", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            Log.d(TAG, "Saving profile: name=$name, phone=$phone, emergencyContact=$emergencyContact")
            sosManager.saveProfile(name, phone, emergencyContact)

            Toast.makeText(this, "✅ Profile Saved!", Toast.LENGTH_SHORT).show()
            Log.d(TAG, "Profile saved successfully")

            finish() // go back to main screen
        }
    }
}
