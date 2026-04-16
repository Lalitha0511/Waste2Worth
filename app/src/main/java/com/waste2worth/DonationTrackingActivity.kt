package com.waste2worth

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.*
import com.google.android.gms.maps.*
import com.google.android.gms.maps.model.*
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

class DonationTrackingActivity : AppCompatActivity(), OnMapReadyCallback {

    companion object {
        private const val LOCATION_REQ = 101
        private const val CALL_REQ = 102
        private const val TRACK_INTERVAL_MS = 10000L
        private const val TRACK_FASTEST_MS = 5000L
        private const val TRACK_MIN_DISPLACEMENT_METERS = 10f
        private const val RTDB_WRITE_MIN_DISTANCE_METERS = 15f
        private const val PICKUP_RADIUS_METERS = 100f
        private const val INDIA_LAT = 20.5937
        private const val INDIA_LNG = 78.9629
        private const val INDIA_ZOOM = 5f
    }

    private val auth = FirebaseAuth.getInstance()
    private val fs = FirebaseFirestore.getInstance()
    private val rtdb = FirebaseDatabase.getInstance().reference

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var locationCallback: LocationCallback? = null
    private var map: GoogleMap? = null

    private var requestId: String? = null
    private var donationId: String? = null
    private var role: String = ""
    private var requestStatus: String = "pending"

    private var donorName = "Donor"
    private var receiverName = "Receiver"

    private var donorPhone = ""
    private var receiverPhone = ""

    private var donorLat: Double? = null
    private var donorLng: Double? = null
    private var orgLat: Double? = null
    private var orgLng: Double? = null
    private var receiverLat: Double? = null
    private var receiverLng: Double? = null
    private var pendingCallNumber: String? = null
    private var lastRtdbWriteLat: Double? = null
    private var lastRtdbWriteLng: Double? = null
    private var isLocationUpdatesActive = false
    private var hasShownLocationUnavailableToast = false

    private lateinit var btnCall: TextView
    private lateinit var btnAction: Button
    private lateinit var btnDelivered: Button
    private lateinit var layoutReceiverActions: LinearLayout
    private lateinit var tvPartyName: TextView
    private lateinit var tvPartyLabel: TextView
    private lateinit var tvDistanceInfo: TextView
    private lateinit var tvStatusBadge: TextView
    private lateinit var tvDonationName: TextView
    private lateinit var tvOrderId: TextView
    private lateinit var tvHudPhase: TextView
    private lateinit var tvHudMeters: TextView
    private lateinit var tvHudPickupState: TextView
    private lateinit var tvMapOverlay: TextView

    private val firestoreListeners = mutableListOf<ListenerRegistration>()
    private val realtimeListeners = mutableListOf<Pair<DatabaseReference, ValueEventListener>>()
    private var hasCameraFramedRoute = false
    private var hasCameraCenteredFallback = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_donation_tracking)

        requestId = intent.getStringExtra("requestId")
        donationId = intent.getStringExtra("donationId")

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        btnCall = findViewById(R.id.btnCallParty)
        btnAction = findViewById(R.id.btnPickedUp)
        btnDelivered = findViewById(R.id.btnDelivered)
        layoutReceiverActions = findViewById(R.id.layoutReceiverActions)
        tvPartyName = findViewById(R.id.tvPartyName)
        tvPartyLabel = findViewById(R.id.tvPartyLabel)
        tvDistanceInfo = findViewById(R.id.tvDistanceInfo)
        tvStatusBadge = findViewById(R.id.tvStatusBadge)
        tvDonationName = findViewById(R.id.tvDonationName)
        tvOrderId = findViewById(R.id.tvOrderId)
        tvHudPhase = findViewById(R.id.tvHudPhase)
        tvHudMeters = findViewById(R.id.tvHudMeters)
        tvHudPickupState = findViewById(R.id.tvHudPickupState)
        tvMapOverlay = findViewById(R.id.tvMapOverlay)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }

        setupMap()
        loadUserRole()
        listenRequestData()
        listenTracking()

        btnCall.setOnClickListener {
            if (role == "receiver") callUser(donorPhone)
            else callUser(receiverPhone)
        }

        btnAction.setOnClickListener {
            updateRequestStatus("pickup_done")
        }

        btnDelivered.setOnClickListener {
            updateRequestStatus("completed")
        }
    }

    // ✅ MAP FIX
    private fun setupMap() {
        val mapFragment = supportFragmentManager
            .findFragmentById(R.id.mapFragment) as SupportMapFragment
        mapFragment.getMapAsync(this)
    }

    override fun onMapReady(googleMap: GoogleMap) {
        map = googleMap
        updateMyLocationLayer()

        map?.uiSettings?.isZoomControlsEnabled = true
        map?.uiSettings?.isMyLocationButtonEnabled = true
        tvMapOverlay.visibility = View.GONE
        renderMap()
    }

    private fun updateMyLocationLayer() {
        val canUseLocation = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        map?.isMyLocationEnabled = canUseLocation
        if (!canUseLocation) {
            tvMapOverlay.visibility = View.VISIBLE
            tvMapOverlay.text = "Allow location to start live tracking"
        }
    }

    // ✅ ROLE
    private fun loadUserRole() {
        val uid = auth.currentUser?.uid ?: return
        fs.collection("users").document(uid).get()
            .addOnSuccessListener {
                role = it.getString("role") ?: ""
                startLocationUpdates()
                updateActionButtons()
            }
            .addOnFailureListener { e ->
                Log.e("ROLE", "Failed to load user role", e)
            }
    }

    private fun listenRequestData() {
        val rId = requestId ?: return
        val registration = fs.collection("requests").document(rId)
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    Log.e("REQUEST", "Request listener error", error)
                    return@addSnapshotListener
                }

                val request = snap ?: return@addSnapshotListener
                requestStatus = request.getString("status") ?: "pending"
                donationId = request.getString("donationId") ?: donationId

                donorPhone = request.getString("donorPhone") ?: ""
                receiverPhone = request.getString("receiverPhone") ?: ""

                donorName = request.getString("donorOrg") ?: "Donor"
                receiverName = request.getString("receiverOrg") ?: "Receiver"

                donorLat = request.getDouble("donorLat")
                donorLng = request.getDouble("donorLng")
                orgLat = request.getDouble("organisationLat")
                    ?: request.getDouble("orgLat")
                orgLng = request.getDouble("organisationLng")
                    ?: request.getDouble("orgLng")

                tvDonationName.text = request.getString("donorName")
                    ?: request.getString("donorOrg")
                    ?: "Donation"
                tvOrderId.text = "Order ID: #${request.id.take(8).uppercase()}"
                updatePartyUi()
                updateActionButtons()
                renderMap()
            }
        firestoreListeners += registration
    }

    private fun startLocationUpdates() {
        if (role.isBlank() || isLocationUpdatesActive) return

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                LOCATION_REQ
            )
            return
        }

        updateMyLocationLayer()

        val request = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY,
            TRACK_INTERVAL_MS
        )
            .setMinUpdateIntervalMillis(TRACK_FASTEST_MS)
            .setMinUpdateDistanceMeters(TRACK_MIN_DISPLACEMENT_METERS)
            .build()

        if (locationCallback == null) {
            locationCallback = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    val loc = result.lastLocation ?: return

                    val rId = requestId ?: return
                    val uid = auth.currentUser?.uid ?: return

                    if (role == "receiver") {
                        receiverLat = loc.latitude
                        receiverLng = loc.longitude
                    } else {
                        donorLat = loc.latitude
                        donorLng = loc.longitude
                    }

                    fs.collection("users").document(uid).update(
                        mapOf(
                            "latitude" to loc.latitude,
                            "longitude" to loc.longitude
                        )
                    ).addOnFailureListener { e ->
                        Log.e("GPS_UPDATE", "Failed to update user location in Firestore", e)
                    }

                    if (shouldWriteTrackingUpdate(loc)) {
                        val updateMap = hashMapOf<String, Any>(
                            "lastUpdatedBy" to uid,
                            "timestamp" to System.currentTimeMillis()
                        )

                        if (role == "receiver") {
                            updateMap["receiverLat"] = loc.latitude
                            updateMap["receiverLng"] = loc.longitude
                            updateMap["receiverLocation/lat"] = loc.latitude
                            updateMap["receiverLocation/lng"] = loc.longitude
                            updateMap["receiverLocation/accuracy"] = loc.accuracy.toDouble()
                        } else {
                            updateMap["donorLat"] = loc.latitude
                            updateMap["donorLng"] = loc.longitude
                            updateMap["donorLocation/lat"] = loc.latitude
                            updateMap["donorLocation/lng"] = loc.longitude
                            updateMap["donorLocation/accuracy"] = loc.accuracy.toDouble()
                        }

                        debugLog("GPS_UPDATE", "Writing RTDB location for ${role.uppercase()} lat=${loc.latitude}, lng=${loc.longitude}")

                        rtdb.child("tracking").child(rId)
                            .updateChildren(updateMap)
                            .addOnFailureListener { e ->
                                Log.e("GPS_UPDATE", "Failed to update tracking location in RTDB", e)
                            }

                        lastRtdbWriteLat = loc.latitude
                        lastRtdbWriteLng = loc.longitude
                    } else {
                        debugLog("GPS_UPDATE", "Skipped RTDB write because movement is <= ${RTDB_WRITE_MIN_DISTANCE_METERS.toInt()}m")
                    }

                    renderMap()
                }
            }
        }

        try {
            fusedLocationClient.requestLocationUpdates(
                request,
                locationCallback!!,
                Looper.getMainLooper()
            )
            isLocationUpdatesActive = true
            debugLog("GPS_UPDATE", "Location updates started")
        } catch (e: SecurityException) {
            Log.e("GPS_UPDATE", "Missing location permission while starting updates", e)
        }
    }

    private fun shouldWriteTrackingUpdate(loc: Location): Boolean {
        val previousLat = lastRtdbWriteLat
        val previousLng = lastRtdbWriteLng

        if (previousLat == null || previousLng == null) return true

        val result = FloatArray(1)
        Location.distanceBetween(
            previousLat,
            previousLng,
            loc.latitude,
            loc.longitude,
            result
        )
        return result[0] > RTDB_WRITE_MIN_DISTANCE_METERS
    }

    private fun stopLocationUpdates() {
        if (!isLocationUpdatesActive) return
        locationCallback?.let { fusedLocationClient.removeLocationUpdates(it) }
        isLocationUpdatesActive = false
        debugLog("GPS_UPDATE", "Location updates stopped")
    }

    private fun listenTracking() {
        val rId = requestId ?: return
        val trackingRef = rtdb.child("tracking").child(rId)

        val trackingListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                donorLat = snapshot.child("donorLat").getValue(Double::class.java)
                    ?: snapshot.child("donorLocation").child("lat").getValue(Double::class.java)
                donorLng = snapshot.child("donorLng").getValue(Double::class.java)
                    ?: snapshot.child("donorLocation").child("lng").getValue(Double::class.java)

                orgLat = snapshot.child("orgLat").getValue(Double::class.java)
                    ?: snapshot.child("organisationLat").getValue(Double::class.java)
                orgLng = snapshot.child("orgLng").getValue(Double::class.java)
                    ?: snapshot.child("organisationLng").getValue(Double::class.java)

                receiverLat = snapshot.child("receiverLat").getValue(Double::class.java)
                    ?: snapshot.child("receiverLocation").child("lat")
                    .getValue(Double::class.java)
                receiverLng = snapshot.child("receiverLng").getValue(Double::class.java)
                    ?: snapshot.child("receiverLocation").child("lng")
                    .getValue(Double::class.java)

                donorPhone = snapshot.child("donorPhone").getValue(String::class.java) ?: ""
                receiverPhone = snapshot.child("receiverPhone").getValue(String::class.java) ?: ""

                debugLog("TRACK", "RTDB donor=($donorLat,$donorLng) receiver=($receiverLat,$receiverLng) org=($orgLat,$orgLng)")

                renderMap()
            }

            override fun onCancelled(error: DatabaseError) {
                Log.e("TRACK", "Tracking listener cancelled: ${error.message}", error.toException())
            }
        }

        trackingRef.addValueEventListener(trackingListener)
        realtimeListeners += trackingRef to trackingListener
    }

    private fun renderMap() {
        val googleMap = map ?: return

        googleMap.clear()

        val receiver = if (receiverLat != null && receiverLng != null)
            LatLng(receiverLat!!, receiverLng!!) else null

        val donor = if (donorLat != null && donorLng != null)
            LatLng(donorLat!!, donorLng!!) else null

        val org = if (orgLat != null && orgLng != null)
            LatLng(orgLat!!, orgLng!!) else null

        receiver?.let {
            googleMap.addMarker(
                MarkerOptions().position(it).title("Receiver")
                    .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_BLUE))
            )
        }

        donor?.let {
            googleMap.addMarker(
                MarkerOptions().position(it).title("Donor")
                    .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN))
            )
        }

        org?.let {
            googleMap.addMarker(
                MarkerOptions().position(it).title("Organisation")
                    .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED))
            )
        }

        val isDeliveryPhase = requestStatus == "pickup_done" || requestStatus == "completed"
        val routeStart = receiver
        val routeEnd = if (isDeliveryPhase) org else donor

        if (routeStart != null && routeEnd != null) {
            googleMap.addPolyline(
                PolylineOptions()
                    .add(routeStart, routeEnd)
                    .width(8f)
                    .color(
                        ContextCompat.getColor(
                            this,
                            if (isDeliveryPhase) android.R.color.holo_green_dark
                            else android.R.color.holo_blue_dark
                        )
                    )
            )

            val meters = distanceMeters(routeStart, routeEnd)
            val prettyDistance = formatDistance(meters)
            tvDistanceInfo.text = "Distance: $prettyDistance"
            tvHudMeters.text = "Distance: $prettyDistance"

            if (!isDeliveryPhase && role == "receiver" && requestStatus == "accepted") {
                val canConfirmPickup = meters <= PICKUP_RADIUS_METERS
                btnAction.isEnabled = canConfirmPickup
                btnAction.alpha = if (canConfirmPickup) 1f else 0.5f
                btnAction.text = if (canConfirmPickup) "Confirm Pickup" else "Reach donor to confirm pickup"
            }

            hasShownLocationUnavailableToast = false
            hasCameraCenteredFallback = false
        } else {
            tvDistanceInfo.text = "Calculating distance..."
            tvHudMeters.text = "Distance: --"

            if (!hasShownLocationUnavailableToast) {
                Toast.makeText(this, "Location data not available", Toast.LENGTH_SHORT).show()
                hasShownLocationUnavailableToast = true
            }

            hasCameraFramedRoute = false
            centerMapOnBestAvailableLocation(googleMap)
        }

        if (routeStart != null && routeEnd != null && !hasCameraFramedRoute) {
            val bounds = LatLngBounds.builder()
                .include(routeStart)
                .include(routeEnd)
                .build()
            googleMap.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 120))
            hasCameraFramedRoute = true
        } else if (routeStart != null && routeEnd != null) {
            googleMap.animateCamera(CameraUpdateFactory.newLatLngZoom(routeStart, 15f))
        }

        tvHudPhase.text = if (isDeliveryPhase) "Phase: Delivery" else "Phase: Pickup"
        tvHudPickupState.text = when (requestStatus) {
            "pending" -> "Pickup status: Waiting acceptance"
            "accepted" -> "Pickup status: In progress"
            "pickup_done" -> "Pickup status: Confirmed"
            "completed" -> "Pickup status: Completed"
            "rejected" -> "Pickup status: Rejected"
            else -> "Pickup status: $requestStatus"
        }
        updateStatusBadge()
    }

    private fun centerMapOnBestAvailableLocation(googleMap: GoogleMap) {
        if (hasCameraCenteredFallback) return
        hasCameraCenteredFallback = true

        val india = LatLng(INDIA_LAT, INDIA_LNG)
        val hasLocationPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasLocationPermission) {
            googleMap.animateCamera(CameraUpdateFactory.newLatLngZoom(india, INDIA_ZOOM))
            return
        }

        try {
            fusedLocationClient.lastLocation
                .addOnSuccessListener { loc ->
                    if (loc != null) {
                        googleMap.animateCamera(
                            CameraUpdateFactory.newLatLngZoom(
                                LatLng(loc.latitude, loc.longitude),
                                12f
                            )
                        )
                    } else {
                        googleMap.animateCamera(CameraUpdateFactory.newLatLngZoom(india, INDIA_ZOOM))
                    }
                }
                .addOnFailureListener {
                    googleMap.animateCamera(CameraUpdateFactory.newLatLngZoom(india, INDIA_ZOOM))
                }
        } catch (e: SecurityException) {
            Log.e("MAP_RENDER", "Location permission missing while centering fallback", e)
            googleMap.animateCamera(CameraUpdateFactory.newLatLngZoom(india, INDIA_ZOOM))
        }
    }

    private fun updatePartyUi() {
        if (role == "receiver") {
            tvPartyLabel.text = "DONOR"
            tvPartyName.text = donorName
        } else {
            tvPartyLabel.text = "RECEIVER"
            tvPartyName.text = receiverName
        }
    }

    private fun updateActionButtons() {
        val isReceiver = role == "receiver"
        layoutReceiverActions.visibility = if (isReceiver) View.VISIBLE else View.GONE

        if (!isReceiver) return

        btnAction.visibility = if (requestStatus == "accepted") View.VISIBLE else View.GONE
        if (requestStatus == "accepted") {
            btnAction.isEnabled = false
            btnAction.alpha = 0.5f
            btnAction.text = "Reach donor to confirm pickup"
        }
        btnDelivered.visibility = if (requestStatus == "pickup_done") View.VISIBLE else View.GONE
    }

    private fun updateStatusBadge() {
        val display = when (requestStatus) {
            "pickup_done" -> "Pickup Done"
            else -> requestStatus.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
        tvStatusBadge.text = display
    }

    private fun updateRequestStatus(newStatus: String) {
        val rId = requestId ?: return
        val dId = donationId ?: return

        fs.collection("requests").document(rId).update("status", newStatus)
            .addOnSuccessListener {
                fs.collection("donations").document(dId).update("status", newStatus)

                val trackingUpdate = when (newStatus) {
                    "pickup_done" -> mapOf<String, Any>("status" to "DELIVERY")
                    "completed" -> mapOf<String, Any>("status" to "COMPLETED")
                    else -> emptyMap()
                }
                if (trackingUpdate.isNotEmpty()) {
                    rtdb.child("tracking").child(rId).updateChildren(trackingUpdate)
                }
                Toast.makeText(this, "Status updated: ${newStatus.uppercase()}", Toast.LENGTH_SHORT).show()
            }
            .addOnFailureListener { e ->
                Log.e("TRACK", "Failed to update request status", e)
            }
    }

    private fun distanceMeters(start: LatLng, end: LatLng): Float {
        val result = FloatArray(1)
        Location.distanceBetween(
            start.latitude,
            start.longitude,
            end.latitude,
            end.longitude,
            result
        )
        return result[0]
    }

    private fun formatDistance(meters: Float): String {
        return if (meters >= 1000f) String.format("%.2f km", meters / 1000f)
        else "${meters.toInt()} m"
    }

    private fun callUser(phone: String) {
        if (phone.isBlank()) {
            Toast.makeText(this, "Phone number not available", Toast.LENGTH_SHORT).show()
            return
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            pendingCallNumber = phone
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.CALL_PHONE),
                CALL_REQ
            )
            return
        }

        val callIntent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$phone"))
        try {
            if (callIntent.resolveActivity(packageManager) == null) {
                throw ActivityNotFoundException("No app found for ACTION_CALL")
            }
            startActivity(callIntent)
        } catch (e: ActivityNotFoundException) {
            Log.e("PHONE", "ACTION_CALL unavailable, trying ACTION_DIAL", e)
            openDialFallback(phone)
        } catch (e: SecurityException) {
            Log.e("PHONE", "CALL_PHONE permission denied at runtime, trying ACTION_DIAL", e)
            openDialFallback(phone)
        }
    }

    private fun openDialFallback(phone: String) {
        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
        try {
            if (dialIntent.resolveActivity(packageManager) == null) {
                throw ActivityNotFoundException("No app found for ACTION_DIAL")
            }
            startActivity(dialIntent)
        } catch (e: ActivityNotFoundException) {
            Log.e("PHONE", "No calling app available", e)
            Toast.makeText(this, "Phone: $phone", Toast.LENGTH_LONG).show()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        when (requestCode) {
            LOCATION_REQ -> {
                if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                    startLocationUpdates()
                } else {
                    Toast.makeText(this, "Enable location permission for live tracking", Toast.LENGTH_SHORT).show()
                    updateMyLocationLayer()
                }
            }

            CALL_REQ -> {
                val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
                val phone = pendingCallNumber
                pendingCallNumber = null

                if (granted && !phone.isNullOrBlank()) {
                    callUser(phone)
                } else if (!granted) {
                    Toast.makeText(this, "Call permission denied", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        startLocationUpdates()
    }

    override fun onStop() {
        super.onStop()
        stopLocationUpdates()
    }

    override fun onDestroy() {
        super.onDestroy()

        stopLocationUpdates()

        firestoreListeners.forEach { it.remove() }
        firestoreListeners.clear()

        realtimeListeners.forEach { (reference, listener) ->
            reference.removeEventListener(listener)
        }
        realtimeListeners.clear()
    }
}