package com.waste2worth

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class DonorRegistrationActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_donor_registration)

        auth = FirebaseAuth.getInstance()
        db   = FirebaseFirestore.getInstance()

        val etContactName = findViewById<EditText>(R.id.etContactName)
        val etOrgName     = findViewById<EditText>(R.id.etOrganizationName)
        val etEmail       = findViewById<EditText>(R.id.etEmail)
        val etPhone       = findViewById<EditText>(R.id.etPhoneNumber)
        val etPassword    = findViewById<EditText>(R.id.etPassword)
        val etAddress     = findViewById<EditText>(R.id.etAddress)
        val btnRegister   = findViewById<Button>(R.id.btnRegisterDonar)
        val tvLogin       = findViewById<TextView>(R.id.tvLogin)

        // Pre-fill from Google or temp
        val prefs       = getSharedPreferences("w2w_prefs", MODE_PRIVATE)
        val googleName  = prefs.getString("google_name", "")  ?: ""
        val googleEmail = prefs.getString("google_email", "") ?: ""
        val tempEmail   = prefs.getString("temp_email", "")   ?: ""
        val tempPwd     = prefs.getString("temp_pwd", "")     ?: ""

        if (googleEmail.isNotEmpty()) {
            etEmail.setText(googleEmail)
            etEmail.isEnabled = false
            etPassword.hint   = "Create a password (min 6 chars)"
        } else if (tempEmail.isNotEmpty()) {
            etEmail.setText(tempEmail)
            if (tempPwd.isNotEmpty()) etPassword.setText(tempPwd)
        }
        if (googleName.isNotEmpty()) etContactName.setText(googleName)

        btnRegister.setOnClickListener {
            val contactName = etContactName.text.toString().trim()
            val orgName     = etOrgName.text.toString().trim()
            val email       = etEmail.text.toString().trim()
            val phone       = etPhone.text.toString().trim()
            val password    = etPassword.text.toString().trim()
            val address     = etAddress.text.toString().trim()

            // Reset errors
            etContactName.error = null; etOrgName.error  = null
            etEmail.error       = null; etPhone.error    = null
            etPassword.error    = null; etAddress.error  = null

            // Validate
            var valid = true
            if (contactName.isEmpty()) {
                etContactName.error = "Required"; valid = false }
            if (orgName.isEmpty()) {
                etOrgName.error = "Required"; valid = false }
            if (email.isEmpty() || !android.util.Patterns.EMAIL_ADDRESS
                    .matcher(email).matches()) {
                etEmail.error = "Valid email required"; valid = false }
            if (phone.isEmpty() || phone.length < 10) {
                etPhone.error = "Valid phone required"; valid = false }
            if (password.length < 6) {
                etPassword.error = "Min 6 characters"; valid = false }
            if (address.isEmpty()) {
                etAddress.error = "Required"; valid = false }
            if (!valid) return@setOnClickListener

            btnRegister.isEnabled = false
            btnRegister.text      = "Saving..."

            val currentUid = auth.currentUser?.uid

            if (currentUid != null) {
                // Google user — just save data
                saveUserData(
                    uid         = currentUid,
                    name        = contactName,
                    orgName     = orgName,
                    email       = email,
                    phone       = phone,
                    address     = address,
                    btn         = btnRegister,
                    prefs       = prefs
                )
            } else {
                // Email user — create account first
                auth.createUserWithEmailAndPassword(email, password)
                    .addOnSuccessListener { result ->
                        saveUserData(
                            uid         = result.user!!.uid,
                            name        = contactName,
                            orgName     = orgName,
                            email       = email,
                            phone       = phone,
                            address     = address,
                            btn         = btnRegister,
                            prefs       = prefs
                        )
                    }
                    .addOnFailureListener { e ->
                        btnRegister.isEnabled = true
                        btnRegister.text      = "Register as Donor"
                        when {
                            e.message?.contains("already-in-use") == true ->
                                etEmail.error = "Email already registered! Please login."
                            else ->
                                Toast.makeText(this,
                                    "Error: ${e.message}",
                                    Toast.LENGTH_LONG).show()
                        }
                    }
            }
        }

        tvLogin.setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
        }
    }

    private fun saveUserData(
        uid: String,
        name: String,
        orgName: String,
        email: String,
        phone: String,
        address: String,
        btn: Button,
        prefs: android.content.SharedPreferences
    ) {
        // IMPORTANT: role must be saved here
        val userData = hashMapOf(
            "uid"       to uid,
            "role"      to "donor",
            "name"      to name,
            "orgName"   to orgName,
            "organisationName" to orgName,
            "email"     to email,
            "phone"     to phone,
            "address"   to address,
            "latitude"  to 0.0,
            "longitude" to 0.0,
            "updatedAt" to com.google.firebase.Timestamp.now()
        )

        db.collection("users").document(uid)
            .set(userData)
            .addOnSuccessListener {
                android.util.Log.d("DONOR_REG",
                    "Saved successfully with role=donor")

                // Clear prefs
                prefs.edit()
                    .remove("temp_email").remove("temp_pwd")
                    .remove("google_name").remove("google_email")
                    .apply()

                Toast.makeText(this,
                    "Welcome, $orgName! 🌿",
                    Toast.LENGTH_SHORT).show()

                // Navigate to Donor Dashboard
                val intent = Intent(this, DonarDashboardActivity::class.java)
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TASK
                startActivity(intent)
                finish()
            }
            .addOnFailureListener { e ->
                android.util.Log.e("DONOR_REG",
                    "Failed to save: ${e.message}")
                btn.isEnabled = true
                btn.text      = "Register as Donor"
                Toast.makeText(this,
                    "Failed to save. Try again.",
                    Toast.LENGTH_SHORT).show()
            }
    }
}