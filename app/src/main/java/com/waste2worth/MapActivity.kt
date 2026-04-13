package com.waste2worth

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

class MapActivity : AppCompatActivity(), OnMapReadyCallback {

    private lateinit var map: GoogleMap
    private val db   = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private var donationsListener: ListenerRegistration? = null

    companion object { private const val LOC_REQ = 200 }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_map)

        val mapFragment = supportFragmentManager
            .findFragmentById(R.id.mapFragment) as SupportMapFragment
        mapFragment.getMapAsync(this)
    }

    override fun onMapReady(googleMap: GoogleMap) {
        map = googleMap

        // Enable zoom controls
        map.uiSettings.isZoomControlsEnabled  = true
        map.uiSettings.isMyLocationButtonEnabled = true

        // Request location permission
        if (ActivityCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED) {
            enableMyLocation()
        } else {
            ActivityCompat.requestPermissions(this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), LOC_REQ)
        }

        // Load donation markers
        loadDonationMarkers()
    }

    private fun enableMyLocation() {
        if (ActivityCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED) return

        map.isMyLocationEnabled = true

        // Center map on current location
        LocationServices.getFusedLocationProviderClient(this)
            .lastLocation
            .addOnSuccessListener { loc ->
                if (loc != null) {
                    val latLng = LatLng(loc.latitude, loc.longitude)
                    map.animateCamera(CameraUpdateFactory.newLatLngZoom(latLng, 13f))
                } else {
                    // Default to Chennai
                    val chennai = LatLng(13.0827, 80.2707)
                    map.animateCamera(CameraUpdateFactory.newLatLngZoom(chennai, 12f))
                }
            }
    }

    private fun loadDonationMarkers() {
        // Real-time listener for donations
        donationsListener = db.collection("donations")
            .whereEqualTo("status", "available")
            .addSnapshotListener { snaps, error ->
                if (error != null) {
                    Toast.makeText(this, "Map error: ${error.message}",
                        Toast.LENGTH_SHORT).show()
                    return@addSnapshotListener
                }

                // Clear existing markers
                map.clear()

                // Add marker for each donation
                snaps?.forEach { doc ->
                    val lat      = doc.getDouble("latitude")  ?: return@forEach
                    val lng      = doc.getDouble("longitude") ?: return@forEach
                    val foodName = doc.getString("foodName")  ?: "Food"
                    val qty      = doc.getString("quantity")  ?: ""
                    val org      = doc.getString("donorOrg")  ?: "Donor"
                    val expiry   = doc.getString("expiryTime") ?: ""

                    val position = LatLng(lat, lng)
                    map.addMarker(
                        MarkerOptions()
                            .position(position)
                            .title("🍽️ $foodName")
                            .snippet("By: $org | Qty: $qty | Expires: $expiry")
                            .icon(BitmapDescriptorFactory.defaultMarker(
                                BitmapDescriptorFactory.HUE_GREEN))
                    )
                }

                // Also add current user marker
                addCurrentUserMarker()
            }
    }

    private fun addCurrentUserMarker() {
        val uid = auth.currentUser?.uid ?: return
        db.collection("users").document(uid).get()
            .addOnSuccessListener { doc ->
                val lat  = doc.getDouble("latitude")  ?: return@addOnSuccessListener
                val lng  = doc.getDouble("longitude") ?: return@addOnSuccessListener
                val name = doc.getString("name")      ?: "Me"
                val role = doc.getString("role")      ?: ""

                val color = if (role == "donor")
                    BitmapDescriptorFactory.HUE_BLUE
                else
                    BitmapDescriptorFactory.HUE_RED

                map.addMarker(
                    MarkerOptions()
                        .position(LatLng(lat, lng))
                        .title("📍 $name (You)")
                        .icon(BitmapDescriptorFactory.defaultMarker(color))
                )
            }
    }

    override fun onRequestPermissionsResult(
        req: Int, perms: Array<String>, results: IntArray
    ) {
        super.onRequestPermissionsResult(req, perms, results)
        if (req == LOC_REQ &&
            results.isNotEmpty() &&
            results[0] == PackageManager.PERMISSION_GRANTED) {
            enableMyLocation()
        } else {
            Toast.makeText(this,
                "Location permission needed for maps",
                Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        donationsListener?.remove()
    }
}