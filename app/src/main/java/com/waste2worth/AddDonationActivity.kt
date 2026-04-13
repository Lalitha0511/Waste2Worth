package com.waste2worth

import android.app.TimePickerDialog
import android.location.Address
import android.location.Geocoder
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.*

class AddDonationActivity : AppCompatActivity() {

    private lateinit var itemsContainer: LinearLayout
    private lateinit var etPrepTime: EditText
    private lateinit var etExpiryTime: EditText
    private lateinit var etAddress: EditText
    private lateinit var etNotes: EditText
    private lateinit var btnAddItem: Button
    private lateinit var btnSubmit: Button

    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_add_donation)

        itemsContainer = findViewById(R.id.itemsContainer)
        etPrepTime = findViewById(R.id.etPrepTime)
        etExpiryTime = findViewById(R.id.etExpiryTime)
        etAddress = findViewById(R.id.etAddress)
        etNotes = findViewById(R.id.etSpecialNotes)
        btnAddItem = findViewById(R.id.btnAddItem)
        btnSubmit = findViewById(R.id.btnSubmitDonation)

        // Add first item by default
        addFoodItemField()

        btnAddItem.setOnClickListener { addFoodItemField() }

        etPrepTime.setOnClickListener { showTimePicker(etPrepTime) }
        etExpiryTime.setOnClickListener { showTimePicker(etExpiryTime) }

        btnSubmit.setOnClickListener { submitDonation() }
    }

    private fun addFoodItemField() {
        val view = LayoutInflater.from(this).inflate(R.layout.item_food_entry, itemsContainer, false)
        val tvRemove = view.findViewById<TextView>(R.id.tvRemoveItem)
        tvRemove.setOnClickListener {
            if (itemsContainer.childCount > 1) {
                itemsContainer.removeView(view)
            } else {
                Toast.makeText(this, "At least one item required", Toast.LENGTH_SHORT).show()
            }
        }
        itemsContainer.addView(view)
    }

    private fun showTimePicker(et: EditText) {
        val calendar = Calendar.getInstance()
        val hour = calendar.get(Calendar.HOUR_OF_DAY)
        val minute = calendar.get(Calendar.MINUTE)

        TimePickerDialog(this, { _, h, m ->
            val amPm = if (h < 12) "AM" else "PM"
            val displayHour = if (h > 12) h - 12 else if (h == 0) 12 else h
            et.setText(String.format(Locale.getDefault(), "%02d:%02d %s", displayHour, m, amPm))
        }, hour, minute, false).show()
    }

    private fun submitDonation() {
        val items = mutableListOf<Map<String, String>>()
        var isValid = true

        for (i in 0 until itemsContainer.childCount) {
            val view = itemsContainer.getChildAt(i)
            val name = view.findViewById<EditText>(R.id.etItemName).text.toString().trim()
            val qty = view.findViewById<EditText>(R.id.etItemQty).text.toString().trim()

            if (name.isEmpty() || qty.isEmpty()) {
                isValid = false
                break
            }
            items.add(mapOf("name" to name, "qty" to qty))
        }

        val addressStr = etAddress.text.toString().trim()
        val prepTime = etPrepTime.text.toString().trim()
        val expiryTime = etExpiryTime.text.toString().trim()

        if (!isValid || items.isEmpty()) {
            Toast.makeText(this, "Please fill all food items and quantities", Toast.LENGTH_SHORT).show()
            return
        }
        if (prepTime.isEmpty() || expiryTime.isEmpty() || addressStr.isEmpty()) {
            Toast.makeText(this, "Please fill time and address", Toast.LENGTH_SHORT).show()
            return
        }

        btnSubmit.isEnabled = false
        btnSubmit.text = "Validating Address..."

        // Geocoding
        val geocoder = Geocoder(this, Locale.getDefault())
        try {
            val addresses: List<Address>? = geocoder.getFromLocationName(addressStr, 1)
            if (addresses != null && addresses.isNotEmpty()) {
                val lat = addresses[0].latitude
                val lng = addresses[0].longitude

                saveToFirestore(items, addressStr, lat, lng, prepTime, expiryTime)
            } else {
                Toast.makeText(this, "Could not find address location", Toast.LENGTH_SHORT).show()
                btnSubmit.isEnabled = true
                btnSubmit.text = "🤲 SUBMIT DONATION"
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Geocoding failed: ${e.message}", Toast.LENGTH_SHORT).show()
            btnSubmit.isEnabled = true
            btnSubmit.text = "🤲 SUBMIT DONATION"
        }
    }

    private fun saveToFirestore(items: List<Map<String, String>>, address: String, lat: Double, lng: Double, prep: String, expiry: String) {
        val uid = auth.currentUser?.uid ?: return
        val donationId = db.collection("donations").document().id

        db.collection("users").document(uid).get()
            .addOnSuccessListener { userDoc ->
                val donorName = userDoc.getString("name") ?: "Donor"
                val donorOrg = userDoc.getString("organisationName")
                    ?: userDoc.getString("orgName")
                    ?: donorName
                val donorPhone = userDoc.getString("phone") ?: ""
                val totalQty = items.sumOf {
                    it["qty"]?.filter { ch -> ch.isDigit() }?.toIntOrNull() ?: 1
                }
                val status = if (prep.isBlank() || expiry.isBlank() || address.isBlank() || donorPhone.isBlank()) {
                    "invalid"
                } else {
                    "available"
                }

                val donationData = hashMapOf(
                    "id" to donationId,
                    "donationId" to donationId,
                    "donorId" to uid,
                    "donorName" to donorName,
                    "donorOrg" to donorOrg,
                    "organisationName" to donorOrg,
                    "donorPhone" to donorPhone,
                    "foodItems" to items.joinToString(", ") { map -> map["name"].orEmpty() }.ifBlank { "Food" },
                    "quantity" to totalQty,
                    "donorAddress" to address,
                    "donorLat" to lat,
                    "donorLng" to lng,
                    "address" to address,
                    "lat" to lat,
                    "lng" to lng,
                    "status" to status,
                    "receiverId" to "",
                    "receiverName" to "",
                    "receiverPhone" to "",
                    "receiverOrg" to "",
                    "orgAddress" to "",
                    "orgLat" to 0.0,
                    "orgLng" to 0.0,
                    "timestamp" to com.google.firebase.Timestamp.now(),
                    // Backward-compatible fields used by existing screens
                    "items" to items,
                    "latitude" to lat,
                    "longitude" to lng,
                    "prepTime" to prep,
                    "expiryTime" to expiry,
                    "notes" to etNotes.text.toString().trim()
                )

                db.collection("donations").document(donationId)
                    .set(donationData)
                    .addOnSuccessListener {
                        Toast.makeText(this, "Donation posted successfully!", Toast.LENGTH_LONG).show()
                        finish()
                    }
                    .addOnFailureListener {
                        Toast.makeText(this, "Failed to post: ${it.message}", Toast.LENGTH_SHORT).show()
                        btnSubmit.isEnabled = true
                        btnSubmit.text = "🤲 SUBMIT DONATION"
                    }
            }
            .addOnFailureListener {
                Toast.makeText(this, "Unable to read profile details", Toast.LENGTH_SHORT).show()
                btnSubmit.isEnabled = true
                btnSubmit.text = "🤲 SUBMIT DONATION"
            }
    }
}
