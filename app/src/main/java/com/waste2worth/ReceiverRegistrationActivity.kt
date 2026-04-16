package com.waste2worth

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.firestore.FirebaseFirestore

class ReceiverRegistrationActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_receiver_registration)

        auth = FirebaseAuth.getInstance()
        db   = FirebaseFirestore.getInstance()

        val etContactName = findViewById<EditText>(R.id.etContactName)
        val etOrgName     = findViewById<EditText>(R.id.etOrganizationName)
        val etEmail       = findViewById<EditText>(R.id.etEmail)
        val etPhone       = findViewById<EditText>(R.id.etPhoneNumber)
        val etNgoLicense  = findViewById<EditText>(R.id.etNgoLicense)
        val etPassword    = findViewById<EditText>(R.id.etPassword)
        val etServiceArea = findViewById<EditText>(R.id.etServiceArea)
        val btnRegister   = findViewById<Button>(R.id.btnRegisterReceiver)
        val tvLogin       = findViewById<TextView>(R.id.tvLogin)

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
            val ngoLicense  = etNgoLicense.text.toString().trim()
            val password    = etPassword.text.toString().trim()
            val serviceArea = etServiceArea.text.toString().trim()

            etContactName.error  = null; etOrgName.error     = null
            etEmail.error        = null; etPhone.error       = null
            etNgoLicense.error   = null
            etPassword.error     = null; etServiceArea.error = null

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
            if (ngoLicense.isEmpty()) {
                etNgoLicense.error = "Required"; valid = false }
            if (password.length < 6) {
                etPassword.error = "Min 6 characters"; valid = false }
            if (serviceArea.isEmpty()) {
                etServiceArea.error = "Required"; valid = false }
            if (!valid) return@setOnClickListener

            btnRegister.isEnabled = false
            btnRegister.text      = "Saving..."

            val currentUid = auth.currentUser?.uid

            if (currentUid != null) {
                // For Google users, link email/password so manual login works too.
                ensureManualLoginCredential(
                    email = email,
                    password = password,
                    btn = btnRegister
                ) {
                    saveUserData(
                        uid         = currentUid,
                        name        = contactName,
                        orgName     = orgName,
                        email       = email,
                        phone       = phone,
                        ngoLicense  = ngoLicense,
                        serviceArea = serviceArea,
                        btn         = btnRegister,
                        prefs       = prefs
                    )
                }
            } else {
                auth.createUserWithEmailAndPassword(email, password)
                    .addOnSuccessListener { result ->
                        saveUserData(
                            uid         = result.user!!.uid,
                            name        = contactName,
                            orgName     = orgName,
                            email       = email,
                            phone       = phone,
                            ngoLicense  = ngoLicense,
                            serviceArea = serviceArea,
                            btn         = btnRegister,
                            prefs       = prefs
                        )
                    }
                    .addOnFailureListener { e ->
                        btnRegister.isEnabled = true
                        btnRegister.text      = "Register as Receiver"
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

    private fun ensureManualLoginCredential(
        email: String,
        password: String,
        btn: Button,
        onReady: () -> Unit
    ) {
        val user = auth.currentUser
        if (user == null) {
            onReady()
            return
        }

        val hasPasswordProvider = user.providerData.any {
            it.providerId == EmailAuthProvider.PROVIDER_ID
        }
        if (hasPasswordProvider) {
            onReady()
            return
        }

        val credential = EmailAuthProvider.getCredential(email, password)
        user.linkWithCredential(credential)
            .addOnSuccessListener { onReady() }
            .addOnFailureListener { e ->
                if (e is FirebaseAuthException && e.errorCode == "PROVIDER_ALREADY_LINKED") {
                    onReady()
                    return@addOnFailureListener
                }

                btn.isEnabled = true
                btn.text = "Register as Receiver"

                when (e) {
                    is FirebaseAuthUserCollisionException -> {
                        Toast.makeText(
                            this,
                            "This email is already linked to another account. Please login.",
                            Toast.LENGTH_LONG
                        ).show()
                    }

                    is FirebaseAuthRecentLoginRequiredException -> {
                        Toast.makeText(
                            this,
                            "Please sign in with Google again and retry.",
                            Toast.LENGTH_LONG
                        ).show()
                    }

                    else -> {
                        Toast.makeText(
                            this,
                            "Could not enable manual login: ${e.message}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
    }

    private fun saveUserData(
        uid: String,
        name: String,
        orgName: String,
        email: String,
        phone: String,
        ngoLicense: String,
        serviceArea: String,
        btn: Button,
        prefs: android.content.SharedPreferences
    ) {
        val userData = hashMapOf(
            "uid"         to uid,
            "role"        to "receiver",
            "name"        to name,
            "orgName"     to orgName,
            "organisationName" to orgName,
            "email"       to email,
            "phone"       to phone,
            "address"     to serviceArea,
            "latitude"    to 0.0,
            "longitude"   to 0.0,
            "ngoLicense"  to ngoLicense,
            "serviceArea" to serviceArea,
            "updatedAt"   to com.google.firebase.Timestamp.now()
        )

        db.collection("users").document(uid)
            .set(userData)
            .addOnSuccessListener {
                android.util.Log.d("RECEIVER_REG",
                    "Saved with role=receiver")

                prefs.edit()
                    .remove("temp_email").remove("temp_pwd")
                    .remove("google_name").remove("google_email")
                    .apply()

                Toast.makeText(this,
                    "Welcome, $orgName! ❤️",
                    Toast.LENGTH_SHORT).show()

                val intent = Intent(this,
                    ReceiverDashboardActivity::class.java)
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TASK
                startActivity(intent)
                finish()
            }
            .addOnFailureListener { e ->
                android.util.Log.e("RECEIVER_REG",
                    "Failed: ${e.message}")
                btn.isEnabled = true
                btn.text      = "Register as Receiver"
                Toast.makeText(this,
                    "Failed to save. Try again.",
                    Toast.LENGTH_SHORT).show()
            }
    }
}