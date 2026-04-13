package com.waste2worth

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.material.tabs.TabLayout
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.QueryDocumentSnapshot
import com.google.firebase.firestore.Query

class ReceiverDashboardActivity : AppCompatActivity() {

    private lateinit var rvDonations: RecyclerView
    private lateinit var tvWelcome: TextView
    private lateinit var tabLayout: TabLayout
    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    
    private var currentOrgName = ""
    private var currentUserName = ""
    private var currentUserPhone = ""
    private var currentUserAddress = ""
    private var currentUserLat = 0.0
    private var currentUserLng = 0.0
    private var snapshotListener: ListenerRegistration? = null
    private val dataList = mutableListOf<Map<String, Any>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_receiver_dashboard)

        rvDonations = findViewById(R.id.rvDonations)
        tvWelcome = findViewById(R.id.tvWelcomeOrg)
        tabLayout = findViewById(R.id.tabLayout)
        findViewById<TextView>(R.id.tvLogout).setOnClickListener { confirmLogout() }

        rvDonations.layoutManager = LinearLayoutManager(this)

        findViewById<TextView>(R.id.tvProfile).setOnClickListener {
            startActivity(Intent(this, ReceiverProfileActivity::class.java))
        }

        // Initialize TabLayout with 3 tabs
        tabLayout.removeAllTabs()
        tabLayout.addTab(tabLayout.newTab().setText("Explore"))
        tabLayout.addTab(tabLayout.newTab().setText("My Requests"))
        tabLayout.addTab(tabLayout.newTab().setText("My Status"))

        loadUserData()
        switchTab(0)

        tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                switchTab(tab?.position ?: 0)
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })
    }

    private fun loadUserData() {
        val uid = auth.currentUser?.uid ?: return
        db.collection("users").document(uid).get()
            .addOnSuccessListener { doc ->
                currentUserName = doc.getString("name") ?: "Receiver"
                currentOrgName = doc.getString("organisationName") ?: doc.getString("orgName") ?: doc.getString("name") ?: "Receiver"
                currentUserPhone = doc.getString("phone") ?: ""
                currentUserAddress = doc.getString("address") ?: ""
                currentUserLat = doc.getDouble("latitude") ?: 0.0
                currentUserLng = doc.getDouble("longitude") ?: 0.0
                tvWelcome.text = "Welcome $currentOrgName 🌿"
            }
    }

    private fun formatItems(rawItems: Any?): String {
        val items = rawItems as? List<*>
        return items
            ?.mapNotNull { it as? Map<*, *> }
            ?.mapNotNull { item ->
                val name = item["name"]?.toString()?.trim().orEmpty()
                val qty = item["qty"]?.toString()?.trim().orEmpty()
                if (name.isBlank()) null else if (qty.isBlank()) name else "$name ($qty)"
            }
            ?.joinToString(", ")
            .orEmpty()
            .ifBlank { "Food details unavailable" }
    }

    private fun switchTab(position: Int) {
        snapshotListener?.remove()
        dataList.clear()
        rvDonations.adapter?.notifyDataSetChanged()

        when (position) {
            0 -> {
                rvDonations.adapter = ReceiverAdapter(dataList, "explore")
                loadAvailableDonations()
            }
            1 -> {
                rvDonations.adapter = ReceiverAdapter(dataList, "requests")
                loadMyRequests()
            }
            2 -> {
                rvDonations.adapter = ReceiverAdapter(dataList, "status")
                loadMyHistory()
            }
        }
    }

    private fun upsertByDocId(doc: QueryDocumentSnapshot) {
        val map = doc.data + ("docId" to doc.id)
        val index = dataList.indexOfFirst { it["docId"] == doc.id }
        if (index >= 0) {
            dataList[index] = map
        } else {
            dataList.add(map)
        }
    }

    private fun removeByDocId(docId: String) {
        val index = dataList.indexOfFirst { it["docId"] == docId }
        if (index >= 0) dataList.removeAt(index)
    }

    private fun loadAvailableDonations() {
        snapshotListener = db.collection("donations")
            .whereEqualTo("status", "available")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, e ->
                if (e != null) return@addSnapshotListener
                snapshot?.documentChanges?.forEach { change ->
                    val donationData = change.document.data
                    val isValid = isValidDonation(donationData)

                    if (!isValid) {
                        db.collection("donations").document(change.document.id)
                            .update("status", "invalid")
                        removeByDocId(change.document.id)
                        return@forEach
                    }

                    when (change.type) {
                        com.google.firebase.firestore.DocumentChange.Type.ADDED,
                        com.google.firebase.firestore.DocumentChange.Type.MODIFIED -> upsertByDocId(change.document)
                        com.google.firebase.firestore.DocumentChange.Type.REMOVED -> removeByDocId(change.document.id)
                    }
                }
                rvDonations.adapter?.notifyDataSetChanged()
            }
    }

    private fun loadMyRequests() {
        val uid = auth.currentUser?.uid ?: return
        snapshotListener = db.collection("requests")
            .whereEqualTo("receiverId", uid)
            .whereIn("status", listOf("pending", "accepted", "pickup_done"))
            .addSnapshotListener { snapshot, e ->
                if (e != null) return@addSnapshotListener
                snapshot?.documentChanges?.forEach { change ->
                    when (change.type) {
                        com.google.firebase.firestore.DocumentChange.Type.ADDED,
                        com.google.firebase.firestore.DocumentChange.Type.MODIFIED -> upsertByDocId(change.document)
                        com.google.firebase.firestore.DocumentChange.Type.REMOVED -> removeByDocId(change.document.id)
                    }
                }
                rvDonations.adapter?.notifyDataSetChanged()
            }
    }

    private fun loadMyHistory() {
        val uid = auth.currentUser?.uid ?: return
        snapshotListener = db.collection("requests")
            .whereEqualTo("receiverId", uid)
            .whereIn("status", listOf("completed", "rejected"))
            .addSnapshotListener { snapshot, e ->
                if (e != null) return@addSnapshotListener
                snapshot?.documentChanges?.forEach { change ->
                    when (change.type) {
                        com.google.firebase.firestore.DocumentChange.Type.ADDED,
                        com.google.firebase.firestore.DocumentChange.Type.MODIFIED -> upsertByDocId(change.document)
                        com.google.firebase.firestore.DocumentChange.Type.REMOVED -> removeByDocId(change.document.id)
                    }
                }
                rvDonations.adapter?.notifyDataSetChanged()
            }
    }

    private fun isValidDonation(data: Map<String, Any>): Boolean {
        val foodItemsText = data["foodItems"]?.toString()?.trim().orEmpty()
        val items = data["items"] as? List<*>
        val quantity = when (val q = data["quantity"]) {
            is Number -> q.toInt()
            is String -> q.filter { it.isDigit() }.toIntOrNull() ?: 0
            else -> {
                items?.sumOf {
                    val row = it as? Map<*, *> ?: return@sumOf 0
                    row["qty"]?.toString()?.filter { c -> c.isDigit() }?.toIntOrNull() ?: 1
                } ?: 0
            }
        }
        val address = (data["address"]?.toString() ?: data["donorAddress"]?.toString()).orEmpty().trim()
        val donorPhone = data["donorPhone"]?.toString().orEmpty().trim()
        val donorLat = data["donorLat"] as? Double
            ?: data["lat"] as? Double
            ?: data["latitude"] as? Double
        val donorLng = data["donorLng"] as? Double
            ?: data["lng"] as? Double
            ?: data["longitude"] as? Double
        val prepTime = data["prepTime"]?.toString().orEmpty().trim()
        val expiryTime = data["expiryTime"]?.toString().orEmpty().trim()

        val hasFood = foodItemsText.isNotEmpty() || !items.isNullOrEmpty()
        val validPrep = prepTime.contains("AM", true) || prepTime.contains("PM", true)
        val validExpiry = expiryTime.contains("AM", true) || expiryTime.contains("PM", true)
        val hasCoords = donorLat != null && donorLng != null
        return hasFood && quantity > 0 && address.isNotEmpty() && donorPhone.isNotEmpty() && hasCoords && validPrep && validExpiry
    }

    private fun getDistanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
            Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
            Math.sin(dLon / 2) * Math.sin(dLon / 2)
        val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
        return r * c
    }


    inner class ReceiverAdapter(val items: List<Map<String, Any>>, val mode: String) : 
        RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val layoutId = if (mode == "explore") R.layout.item_donation_receiver else R.layout.item_request_receiver
            val view = LayoutInflater.from(parent.context).inflate(layoutId, parent, false)
            return object : RecyclerView.ViewHolder(view) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val itemData = items[position]
            val view = holder.itemView

            if (mode == "explore") {
                view.findViewById<TextView>(R.id.tvDonorName).text = itemData["donorOrg"] as? String ?: "Donor"
                view.findViewById<TextView>(R.id.tvItemsList).text = formatItems(itemData["items"]).replace(", ", "\n• ").let { if (it.startsWith("\n• ")) it.removePrefix("\n") else "• $it" }
                view.findViewById<TextView>(R.id.tvPrepTime).text = "Prep: ${itemData["prepTime"]}"
                view.findViewById<TextView>(R.id.tvExpiryTime).text = "Exp: ${itemData["expiryTime"]}"
                view.findViewById<TextView>(R.id.tvAddress).text = "📍 ${itemData["address"]}"

                val btnReq = view.findViewById<Button>(R.id.btnRequestFood)
                btnReq.setOnClickListener { requestFood(itemData) }
            } else {
                val status = itemData["status"].toString()
                val tvStatus = view.findViewById<TextView>(R.id.tvRequestStatus)
                tvStatus.text = status.uppercase()
                tvStatus.setTextColor(Color.parseColor(when(status) {
                    "pending" -> "#FB8C00"
                    "accepted" -> "#1565C0"
                    "pickup_done" -> "#6A1B9A"
                    "completed" -> "#2E7D32"
                    "rejected" -> "#F44336"
                    else -> "#777777"
                }))

                view.findViewById<TextView>(R.id.tvRequestItems).text = formatItems(itemData["items"])

                val btnTrack = view.findViewById<Button>(R.id.btnTrackPickup)
                
                if (status == "accepted" || status == "pickup_done") {
                    btnTrack.visibility = View.VISIBLE
                    btnTrack.text = if (status == "accepted") "TRACK PICKUP" else "TRACK DELIVERY"
                    btnTrack.setOnClickListener {
                        val requestId = (itemData["docId"] as? String)
                            ?.takeIf { it.isNotBlank() }
                            ?: (itemData["id"] as? String)?.takeIf { it.isNotBlank() }

                        if (requestId == null) {
                            Toast.makeText(view.context, "Unable to open tracking for this request", Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }

                        val intent = Intent(view.context, DonationTrackingActivity::class.java)
                        intent.putExtra("requestId", requestId)
                        intent.putExtra("donationId", itemData["donationId"]?.toString().orEmpty())
                        view.context.startActivity(intent)
                    }
                    
                    // Show Call button and donor info
                    val donorPhone = itemData["donorPhone"] as? String
                    if (donorPhone != null) {
                        Toast.makeText(view.context, "Donor: ${itemData["donorOrg"]} ($donorPhone)", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    btnTrack.visibility = View.GONE
                }
            }
        }

        override fun getItemCount() = items.size
    }


    private fun requestFood(donation: Map<String, Any>) {
        val uid = auth.currentUser?.uid ?: return
        val donationId = donation["docId"]?.toString().orEmpty()
        if (donationId.isBlank()) {
            Toast.makeText(this, "Unable to request this donation", Toast.LENGTH_SHORT).show()
            return
        }

        val requestId = db.collection("requests").document().id
        val requestData = hashMapOf(
            "id" to requestId,
            "donationId" to donationId,
            "donorId" to donation["donorId"],
            "donorName" to (donation["donorName"] ?: donation["donorOrg"] ?: "Donor"),
            "donorOrg" to (donation["donorOrg"] ?: donation["organisationName"] ?: "Donor"),
            "donorPhone" to (donation["donorPhone"] ?: ""),
            "receiverId" to uid,
            "receiverName" to currentUserName,
            "receiverOrg" to currentOrgName,
            "organisationName" to currentOrgName,
            "receiverPhone" to currentUserPhone,
            "receiverAddress" to currentUserAddress,
            "receiverLat" to currentUserLat,
            "receiverLng" to currentUserLng,
            "organisationLat" to currentUserLat,
            "organisationLng" to currentUserLng,
            "items" to donation["items"],
            "status" to "pending",
            "timestamp" to com.google.firebase.Timestamp.now(),
            "createdAt" to com.google.firebase.Timestamp.now()
        )
        db.collection("requests").document(requestId).set(requestData)
            .addOnSuccessListener {
                db.collection("donations").document(donationId).update(
                    mapOf(
                        "status" to "requested",
                        "receiverId" to uid,
                        "receiverName" to currentUserName,
                        "receiverPhone" to currentUserPhone,
                        "receiverOrg" to currentOrgName,
                        "organisationName" to currentOrgName,
                        "orgAddress" to currentUserAddress,
                        "orgLat" to currentUserLat,
                        "orgLng" to currentUserLng
                    )
                )
                Toast.makeText(this, "Request sent!", Toast.LENGTH_SHORT).show()
                tabLayout.getTabAt(1)?.select()
            }
    }

    private fun confirmLogout() {
        AlertDialog.Builder(this)
            .setTitle("Logout")
            .setMessage("Are you sure?")
            .setPositiveButton("Yes") { _, _ ->
                auth.signOut()
                val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).build()
                GoogleSignIn.getClient(this, gso).signOut()
                val intent = Intent(this, LoginActivity::class.java)
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                startActivity(intent)
                finish()
            }.setNegativeButton("No", null).show()
    }

    override fun onDestroy() {
        super.onDestroy()
        snapshotListener?.remove()
    }
}
