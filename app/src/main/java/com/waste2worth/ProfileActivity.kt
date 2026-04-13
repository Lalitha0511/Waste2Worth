package com.waste2worth

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class ProfileActivity : AppCompatActivity() {

    private lateinit var fusedLocation: FusedLocationProviderClient
    private val auth = FirebaseAuth.getInstance()
    private val db   = FirebaseFirestore.getInstance()

    private var latitude  = 0.0
    private var longitude = 0.0
    private var userRole  = "donor"

    companion object { private const val LOCATION_REQ = 100 }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_profile)

        userRole        = intent.getStringExtra("role") ?: "donor"
        fusedLocation   = LocationServices.getFusedLocationProviderClient(this)

        val etName    = findViewById<EditText>(R.id.etName)
        val etPhone   = findViewById<EditText>(R.id.etPhone)
        val etAddress = findViewById<EditText>(R.id.etAddress)
        val tvLocation= findViewById<TextView>(R.id.tvLocation)
        val btnGetLoc = findViewById<Button>(R.id.btnGetLocation)
        val btnSave   = findViewById<Button>(R.id.btnSaveProfile)

        // Pre-fill from Google
        val prefs = getSharedPreferences("w2w", MODE_PRIVATE)
        val gName = prefs.getString("google_name", "") ?: ""
        if (gName.isNotEmpty()) etName.setText(gName)

        // Get location
        btnGetLoc.setOnClickListener { requestLocation(tvLocation) }

        // Save profile
        btnSave.setOnClickListener {
            val name    = etName.text.toString().trim()
            val phone   = etPhone.text.toString().trim()
            val address = etAddress.text.toString().trim()

            if (name.isEmpty())    { etName.error = "Required";    return@setOnClickListener }
            if (phone.isEmpty())   { etPhone.error = "Required";   return@setOnClickListener }
            if (address.isEmpty()) { etAddress.error = "Required"; return@setOnClickListener }

            val uid = auth.currentUser?.uid ?: return@setOnClickListener
            val email = auth.currentUser?.email ?: ""

            btnSave.isEnabled = false
            btnSave.text      = "Saving..."

            val data = hashMapOf(
                "uid"       to uid,
                "name"      to name,
                "email"     to email,
                "phone"     to phone,
                "address"   to address,
                "role"      to userRole,
                "latitude"  to latitude,
                "longitude" to longitude,
                "updatedAt" to com.google.firebase.Timestamp.now()
            )

            db.collection("users").document(uid)
                .set(data)
                .addOnSuccessListener {
                    Toast.makeText(this, "Profile saved! ✅",
                        Toast.LENGTH_SHORT).show()
                    val dest = if (userRole == "donor")
                        DonarDashboardActivity::class.java
                    else
                        ReceiverDashboardActivity::class.java
                    startActivity(Intent(this, dest).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_CLEAR_TASK
                    })
                    finish()
                }
                .addOnFailureListener {
                    btnSave.isEnabled = true
                    btnSave.text      = "Save Profile"
                    Toast.makeText(this, "Failed: ${it.message}",
                        Toast.LENGTH_SHORT).show()
                }
        }
    }

    private fun requestLocation(tvLocation: TextView) {
        if (ActivityCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),
                LOCATION_REQ)
            return
        }
        getLocation(tvLocation)
    }

    private fun getLocation(tvLocation: TextView) {
        if (ActivityCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED) return

        fusedLocation.lastLocation
            .addOnSuccessListener { loc: Location? ->
                if (loc != null) {
                    latitude  = loc.latitude
                    longitude = loc.longitude
                    tvLocation.text =
                        "📍 Lat: ${"%.4f".format(latitude)}, " +
                                "Lng: ${"%.4f".format(longitude)}"
                    Toast.makeText(this, "Location captured! ✅",
                        Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this,
                        "Could not get location. Try again.",
                        Toast.LENGTH_SHORT).show()
                }
            }
    }

    override fun onRequestPermissionsResult(
        req: Int, perms: Array<String>, results: IntArray
    ) {
        super.onRequestPermissionsResult(req, perms, results)
        if (req == LOCATION_REQ &&
            results.isNotEmpty() &&
            results[0] == PackageManager.PERMISSION_GRANTED) {
            getLocation(findViewById(R.id.tvLocation))
        } else {
            Toast.makeText(this,
                "Location permission denied",
                Toast.LENGTH_SHORT).show()
        }
    }
}