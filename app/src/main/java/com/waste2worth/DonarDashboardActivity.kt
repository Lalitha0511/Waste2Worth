package com.waste2worth

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.firestore.FirebaseFirestore

class DonarDashboardActivity : AppCompatActivity() {

    private val auth = FirebaseAuth.getInstance()
    private val db   = FirebaseFirestore.getInstance()
    private val rtdb = FirebaseDatabase.getInstance().reference

    private var userName    = ""
    private var userOrg     = ""
    private var userEmail   = ""
    private var userPhone   = ""
    private var userAddress = ""
    private var userLat = 0.0
    private var userLng = 0.0

    private lateinit var rvRecentActivity: RecyclerView
    private val messageItems = mutableListOf<DashboardMessage>()
    private lateinit var messageAdapter: DonorMessageAdapter

    data class DashboardMessage(
        val title: String,
        val body: String,
        val statusLabel: String,
        val foodName: String,
        val requestId: String? = null,
        val donationId: String? = null,
        val showActions: Boolean = false
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_donor_dashboard)

        rvRecentActivity = findViewById(R.id.rvRecentActivity)
        rvRecentActivity.layoutManager = LinearLayoutManager(this)
        messageAdapter = DonorMessageAdapter(messageItems)
        rvRecentActivity.adapter = messageAdapter
        showMessages(
            listOf(
                DashboardMessage(
                    title = "Tap My Donations or Requests",
                    body = "Your latest food updates will appear here in white cards.",
                    statusLabel = "INFO",
                    foodName = "general"
                )
            )
        )

        loadProfile()

        findViewById<TextView>(R.id.tvProfileShortcut)?.setOnClickListener {
            startActivity(Intent(this, DonorProfileActivity::class.java))
        }

        // Logout
        findViewById<ImageView>(R.id.ivLogout)?.setOnClickListener { confirmLogout() }

        // Cards
        findViewById<CardView>(R.id.cardAddDonation)?.setOnClickListener {
            startActivity(Intent(this, AddDonationActivity::class.java))
        }
        
        findViewById<CardView>(R.id.cardMyDonations)?.setOnClickListener {
            loadMyDonations()
        }
        
        findViewById<CardView>(R.id.cardRequests)?.setOnClickListener {
            loadRequests()
        }
        
        findViewById<CardView>(R.id.cardTrackMap)?.setOnClickListener {
            // Show donor's own location for active donations on map
            openDonorMap()
        }

        findViewById<CardView>(R.id.cardLogout)?.setOnClickListener {
            confirmLogout()
        }

        observeDashboardStats()

        // Bottom nav
        findViewById<LinearLayout>(R.id.navHome)?.setOnClickListener { }
        findViewById<LinearLayout>(R.id.navDonate)?.setOnClickListener {
            startActivity(Intent(this, AddDonationActivity::class.java))
        }
        findViewById<LinearLayout>(R.id.navStats)?.setOnClickListener { showStats() }
        findViewById<LinearLayout>(R.id.navProfile)?.setOnClickListener { showProfile() }
    }

    private fun openDonorMap() {
        val uid = auth.currentUser?.uid ?: return
        db.collection("requests")
            .whereEqualTo("donorId", uid)
            .whereIn("status", listOf("accepted", "pickup_done"))
            .limit(1)
            .get()
            .addOnSuccessListener { docs ->
                if (!docs.isEmpty) {
                    val request = docs.documents[0]
                    val intent = Intent(this, DonationTrackingActivity::class.java)
                    intent.putExtra("requestId", request.id)
                    intent.putExtra("donationId", request.getString("donationId") ?: "")
                    startActivity(intent)
                } else {
                    Toast.makeText(this, "No active tracking request found", Toast.LENGTH_SHORT).show()
                }
            }
    }

    private fun loadProfile() {
        val uid = auth.currentUser?.uid ?: return
        db.collection("users").document(uid)
            .addSnapshotListener { snap, _ ->
                if (snap != null && snap.exists()) {
                    userName    = snap.getString("name")    ?: ""
                    userOrg     = snap.getString("organisationName") ?: snap.getString("orgName") ?: ""
                    userEmail   = snap.getString("email")   ?: ""
                    userPhone   = snap.getString("phone")   ?: ""
                    userAddress = snap.getString("address") ?: ""
                    userLat     = snap.getDouble("latitude") ?: 0.0
                    userLng     = snap.getDouble("longitude") ?: 0.0
                    findViewById<TextView>(R.id.tvGreetingName)?.text = "Hello, $userOrg"
                }
            }
    }

    private fun loadMyDonations() {
        val uid = auth.currentUser?.uid ?: return
        db.collection("donations")
            .whereEqualTo("donorId", uid)
            .get()
            .addOnSuccessListener { docs ->
                val cards = mutableListOf<DashboardMessage>()

                docs.forEach { doc ->
                    if (!isValidDonation(doc.data)) {
                        db.collection("donations").document(doc.id).update("status", "invalid")
                        return@forEach
                    }

                    val status = doc.getString("status") ?: "posted"
                    val (foodName, qty) = extractDonationPreview(doc.data)
                    val section = if (status.lowercase() == "completed") "Completed" else "Active"
                    val org = doc.getString("organisationName") ?: doc.getString("donorOrg") ?: userOrg
                    val prepTime = doc.getString("prepTime") ?: "--"
                    val expiryTime = doc.getString("expiryTime") ?: "--"
                    val address = doc.getString("address") ?: doc.getString("donorAddress") ?: "--"
                    cards.add(
                        DashboardMessage(
                            title = "My Donation",
                            body = "Type: $section\nFood: $foodName\nQuantity: $qty\nOrganisation: $org\nPrep: $prepTime\nAddress: $address\nExpiry: $expiryTime\nStatus: ${status.uppercase()}",
                            statusLabel = status.uppercase(),
                            foodName = foodName
                        )
                    )
                }

                if (cards.isEmpty()) {
                    cards.add(
                        DashboardMessage(
                            title = "My Donation",
                            body = "No donations yet. Add your first donation from the dashboard.",
                            statusLabel = "EMPTY",
                            foodName = "general"
                        )
                    )
                }
                showMessages(cards)
            }
            .addOnFailureListener {
                showMessages(
                    listOf(
                        DashboardMessage(
                            title = "My Donation",
                            body = "Unable to load donations right now. Please try again.",
                            statusLabel = "ERROR",
                            foodName = "general"
                        )
                    )
                )
            }
    }

    private fun isValidDonation(data: Map<String, Any>): Boolean {
        val (foodName, _) = extractDonationPreview(data)
        val quantity = estimateQuantity(data)
        val address = (data["address"]?.toString() ?: data["donorAddress"]?.toString()).orEmpty().trim()
        val prepTime = data["prepTime"]?.toString().orEmpty().trim()
        val expiryTime = data["expiryTime"]?.toString().orEmpty().trim()
        val donorPhone = data["donorPhone"]?.toString().orEmpty().trim()
        val lat = data["donorLat"] as? Double ?: data["lat"] as? Double ?: data["latitude"] as? Double
        val lng = data["donorLng"] as? Double ?: data["lng"] as? Double ?: data["longitude"] as? Double

        val validPrep = prepTime.contains("AM", true) || prepTime.contains("PM", true)
        val validExpiry = expiryTime.contains("AM", true) || expiryTime.contains("PM", true)
        return foodName.isNotBlank() && foodName != "Food" && quantity > 0 &&
            address.isNotBlank() && donorPhone.isNotBlank() && lat != null && lng != null &&
            validPrep && validExpiry
    }

    private fun loadRequests() {
        db.collection("requests")
            .whereEqualTo("status", "pending")
            .get()
            .addOnSuccessListener { snapshot ->
                val cards = mutableListOf<DashboardMessage>()

                snapshot.forEach { request ->
                    val receiverOrg = request.getString("receiverOrg") ?: "NGO"
                    val donationId = request.getString("donationId") ?: ""
                    val (foodName, qty) = extractFirstItem(request.get("items"))
                    if (donationId.isBlank()) return@forEach

                    cards.add(
                        DashboardMessage(
                            title = "Request from $receiverOrg",
                            body = "Requested food: $foodName\nQuantity: $qty\nTap Accept or Reject below.",
                            statusLabel = (request.getString("status") ?: "pending").uppercase(),
                            foodName = foodName,
                            requestId = request.id,
                            donationId = donationId,
                            showActions = true
                        )
                    )
                }

                if (cards.isEmpty()) {
                    cards.add(
                        DashboardMessage(
                            title = "Requests",
                            body = "No pending requests right now.",
                            statusLabel = "EMPTY",
                            foodName = "general"
                        )
                    )
                }
                showMessages(cards)
            }
            .addOnFailureListener {
                showMessages(
                    listOf(
                        DashboardMessage(
                            title = "Requests",
                            body = "Unable to load requests now. Please retry.",
                            statusLabel = "ERROR",
                            foodName = "general"
                        )
                    )
                )
            }
    }

    private fun acceptRequest(requestId: String, donationId: String) {
        db.collection("requests").document(requestId).get().addOnSuccessListener { requestDoc ->
            val receiverId = requestDoc.getString("receiverId") ?: ""
            val receiverName = requestDoc.getString("receiverName") ?: ""
            val receiverOrg = requestDoc.getString("receiverOrg") ?: ""
            val receiverPhone = requestDoc.getString("receiverPhone") ?: ""
            val receiverAddress = requestDoc.getString("receiverAddress") ?: ""
            val receiverLat = requestDoc.getDouble("receiverLat")
                ?: requestDoc.getDouble("organisationLat")
                ?: 0.0
            val receiverLng = requestDoc.getDouble("receiverLng")
                ?: requestDoc.getDouble("organisationLng")
                ?: 0.0

            db.collection("donations").document(donationId).get().addOnSuccessListener { donationDoc ->
                val donorLat = donationDoc.getDouble("donorLat")
                    ?: donationDoc.getDouble("latitude")
                    ?: donationDoc.getDouble("lat")
                    ?: userLat
                val donorLng = donationDoc.getDouble("donorLng")
                    ?: donationDoc.getDouble("longitude")
                    ?: donationDoc.getDouble("lng")
                    ?: userLng

                db.collection("requests").document(requestId).update(
                    mapOf(
                        "status" to "accepted",
                        "donorId" to (auth.currentUser?.uid ?: ""),
                        "donorName" to userName,
                        "donorOrg" to userOrg,
                        "donorPhone" to userPhone,
                        "receiverId" to receiverId,
                        "receiverName" to receiverName,
                        "receiverOrg" to receiverOrg,
                        "receiverPhone" to receiverPhone,
                        "receiverAddress" to receiverAddress,
                        "receiverLat" to receiverLat,
                        "receiverLng" to receiverLng,
                        "organisationLat" to receiverLat,
                        "organisationLng" to receiverLng,
                        "donorLat" to donorLat,
                        "donorLng" to donorLng
                    )
                ).addOnSuccessListener {
                    db.collection("donations").document(donationId).update(
                        mapOf(
                            "status" to "accepted",
                            "receiverId" to receiverId,
                            "receiverName" to receiverName,
                            "receiverPhone" to receiverPhone,
                            "receiverOrg" to receiverOrg,
                            "orgAddress" to receiverAddress,
                            "orgLat" to receiverLat,
                            "orgLng" to receiverLng,
                            "donorName" to userName,
                            "donorOrg" to userOrg,
                            "donorPhone" to userPhone
                        )
                    )

                    rtdb.child("tracking").child(requestId).updateChildren(
                        mapOf<String, Any>(
                            "status" to "PICKUP",
                            "donorLat" to donorLat,
                            "donorLng" to donorLng,
                            "orgLat" to receiverLat,
                            "orgLng" to receiverLng,
                            "receiverLat" to receiverLat,
                            "receiverLng" to receiverLng,
                            "donorPhone" to userPhone,
                            "receiverPhone" to receiverPhone
                        )
                    )

                    val intent = Intent(this, DonationTrackingActivity::class.java)
                    intent.putExtra("requestId", requestId)
                    intent.putExtra("donationId", donationId)
                    startActivity(intent)
                    loadRequests()
                }
            }
        }
    }

    private fun rejectRequest(requestId: String) {
        db.collection("requests").document(requestId).get().addOnSuccessListener { requestDoc ->
            val donationId = requestDoc.getString("donationId") ?: ""
            db.collection("requests").document(requestId).update("status", "rejected")
            .addOnSuccessListener {
                if (donationId.isNotBlank()) {
                    db.collection("donations").document(donationId).update("status", "available")
                }
                Toast.makeText(this, "Request rejected", Toast.LENGTH_SHORT).show()
                loadRequests()
            }
        }
    }

    private fun showMessages(messages: List<DashboardMessage>) {
        messageItems.clear()
        messageItems.addAll(messages)
        messageAdapter.notifyDataSetChanged()
    }

    private fun extractFirstItem(rawItems: Any?): Pair<String, String> {
        val first = (rawItems as? List<*>)?.firstOrNull() as? Map<*, *>
        val name = first?.get("name")?.toString()?.ifBlank { "Food" } ?: "Food"
        val qty = first?.get("qty")?.toString()?.ifBlank { "Not mentioned" } ?: "Not mentioned"
        return name to qty
    }

    private fun extractDonationPreview(data: Map<String, Any>): Pair<String, String> {
        val itemPreview = extractFirstItem(data["items"])
        if (itemPreview.first != "Food" || itemPreview.second != "Not mentioned") return itemPreview

        val foodItems = data["foodItems"]?.toString()?.ifBlank { "Food" } ?: "Food"
        val quantity = data["quantity"]?.toString()?.ifBlank { "Not mentioned" } ?: "Not mentioned"
        return foodItems to quantity
    }

    private fun estimateQuantity(data: Map<String, Any>): Int {
        val q = when (val quantity = data["quantity"]) {
            is Number -> quantity.toInt()
            is String -> quantity.toIntOrNull() ?: 0
            else -> 0
        }
        if (q > 0) return q

        val items = data["items"] as? List<*> ?: return 0
        return items.sumOf {
            val row = it as? Map<*, *> ?: return@sumOf 0
            row["qty"]?.toString()?.filter { c -> c.isDigit() }?.toIntOrNull() ?: 1
        }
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

    private fun observeDashboardStats() {
        val uid = auth.currentUser?.uid ?: return
        db.collection("donations")
            .whereEqualTo("donorId", uid)
            .addSnapshotListener { snapshot, _ ->
                val docs = snapshot?.documents.orEmpty()
                val completedQuantity = docs
                    .filter {
                        val status = it.getString("status")?.lowercase().orEmpty()
                        status == "completed"
                    }
                    .sumOf { estimateQuantity(it.data.orEmpty()) }

                findViewById<TextView>(R.id.tvTotalSaved)?.text = "$completedQuantity Kg"
                findViewById<TextView>(R.id.tvImpact)?.text = "${completedQuantity * 2} Meals"
            }
    }

    private fun getStatusColor(statusLabel: String): Int {
        return when (statusLabel.lowercase()) {
            "pending", "requested" -> Color.parseColor("#FB8C00")
            "accepted" -> Color.parseColor("#1565C0")
            "pickup", "pickup_done" -> Color.parseColor("#6A1B9A")
            "completed" -> Color.parseColor("#2E7D32")
            "rejected" -> Color.parseColor("#C62828")
            "error" -> Color.parseColor("#C62828")
            else -> Color.parseColor("#455A64")
        }
    }

    private fun getFoodAccentColor(foodName: String): Int {
        val key = foodName.lowercase()
        return when {
            key.contains("rice") || key.contains("bread") || key.contains("roti") || key.contains("wheat") -> Color.parseColor("#8D6E63")
            key.contains("milk") || key.contains("paneer") || key.contains("curd") || key.contains("dairy") -> Color.parseColor("#039BE5")
            key.contains("fruit") || key.contains("apple") || key.contains("banana") || key.contains("orange") -> Color.parseColor("#FB8C00")
            key.contains("veg") || key.contains("vegetable") || key.contains("salad") || key.contains("curry") -> Color.parseColor("#43A047")
            key.contains("chicken") || key.contains("meat") || key.contains("fish") || key.contains("egg") -> Color.parseColor("#E53935")
            key.contains("sweet") || key.contains("dessert") -> Color.parseColor("#8E24AA")
            else -> Color.parseColor("#2E7D32")
        }
    }

    private fun getContrastColor(backgroundColor: Int): Int {
        val darkness = 1 - (0.299 * Color.red(backgroundColor) + 0.587 * Color.green(backgroundColor) + 0.114 * Color.blue(backgroundColor)) / 255
        return if (darkness >= 0.45) Color.WHITE else Color.BLACK
    }

    private fun softenColor(color: Int, amount: Float = 0.88f): Int {
        val r = (Color.red(color) * (1f - amount) + 255 * amount).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * (1f - amount) + 255 * amount).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * (1f - amount) + 255 * amount).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun getFoodImageRes(foodName: String): Int {
        val key = foodName.lowercase()
        return when {
            key.contains("fruit") || key.contains("apple") || key.contains("banana") || key.contains("orange") -> android.R.drawable.ic_menu_camera
            key.contains("veg") || key.contains("vegetable") || key.contains("salad") -> android.R.drawable.ic_menu_crop
            key.contains("rice") || key.contains("bread") || key.contains("roti") || key.contains("meal") -> android.R.drawable.ic_menu_agenda
            key.contains("milk") || key.contains("paneer") || key.contains("dairy") -> android.R.drawable.ic_menu_gallery
            key.contains("chicken") || key.contains("meat") || key.contains("fish") || key.contains("egg") -> android.R.drawable.ic_menu_compass
            else -> R.drawable.logo
        }
    }

    inner class DonorMessageAdapter(private val items: List<DashboardMessage>) :
        RecyclerView.Adapter<DonorMessageAdapter.MessageViewHolder>() {

        inner class MessageViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val accentTop: View = view.findViewById(R.id.vAccentTop)
            val ivFood: ImageView = view.findViewById(R.id.ivFoodPreview)
            val tvTitle: TextView = view.findViewById(R.id.tvMessageTitle)
            val tvBody: TextView = view.findViewById(R.id.tvMessageBody)
            val tvStatus: TextView = view.findViewById(R.id.tvStatusChip)
            val btnAccept: Button = view.findViewById(R.id.btnAcceptRequest)
            val btnReject: Button = view.findViewById(R.id.btnRejectRequest)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MessageViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_donor_message, parent, false)
            return MessageViewHolder(view)
        }

        override fun onBindViewHolder(holder: MessageViewHolder, position: Int) {
            val message = items[position]
            val accentColor = getFoodAccentColor(message.foodName)
            val surfaceColor = softenColor(accentColor)
            (holder.itemView as? CardView)?.setCardBackgroundColor(surfaceColor)
            holder.accentTop.setBackgroundColor(accentColor)

            holder.ivFood.setImageResource(getFoodImageRes(message.foodName))
            holder.tvTitle.text = message.title
            holder.tvTitle.setTextColor(accentColor)
            holder.tvBody.text = message.body
            holder.tvBody.setTextColor(Color.parseColor("#263238"))
            holder.tvStatus.text = message.statusLabel

            val statusColor = getStatusColor(message.statusLabel)

            holder.tvStatus.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 24f
                setColor(statusColor)
            }
            holder.tvStatus.setTextColor(getContrastColor(statusColor))

            if (message.showActions && !message.requestId.isNullOrBlank() && !message.donationId.isNullOrBlank()) {
                holder.btnAccept.visibility = View.VISIBLE
                holder.btnReject.visibility = View.VISIBLE
                holder.btnAccept.setOnClickListener { acceptRequest(message.requestId, message.donationId) }
                holder.btnReject.setOnClickListener { rejectRequest(message.requestId) }
            } else {
                holder.btnAccept.visibility = View.GONE
                holder.btnReject.visibility = View.GONE
            }

            holder.itemView.setOnClickListener {
                showModernDialog(
                    icon = "📦",
                    title = message.title,
                    content = message.body
                )
            }
        }

        override fun getItemCount(): Int = items.size
    }

    private fun showStats() {
        val uid = auth.currentUser?.uid ?: return
        db.collection("donations").whereEqualTo("donorId", uid).get().addOnSuccessListener { docs ->
            val completed = docs.count {
                val status = it.getString("status")?.lowercase().orEmpty()
                status == "completed"
            }
            showModernDialog(
                icon = "📊",
                title = "My Stats",
                content = "📦 Total Donations: ${docs.size()}\n✅ Completed: $completed"
            )
        }
    }

    private fun showProfile() {
        startActivity(Intent(this, DonorProfileActivity::class.java))
    }

    private fun confirmLogout() {
        showModernDialog(
            icon = "🚪",
            title = "Logout",
            content = "Are you sure you want to logout?",
            primaryText = "Logout"
        ) {
            auth.signOut()
            val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).build()
            GoogleSignIn.getClient(this, gso).signOut()
            val intent = Intent(this, LoginActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
        }
    }

    private fun showModernDialog(
        icon: String,
        title: String,
        content: String,
        primaryText: String? = null,
        onPrimaryClick: (() -> Unit)? = null
    ) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_modern_info, null)
        val tvIcon = dialogView.findViewById<TextView>(R.id.tvDialogIcon)
        val tvTitle = dialogView.findViewById<TextView>(R.id.tvDialogTitle)
        val tvContent = dialogView.findViewById<TextView>(R.id.tvDialogContent)
        val btnClose = dialogView.findViewById<Button>(R.id.btnDialogClose)
        val btnPrimary = dialogView.findViewById<Button>(R.id.btnDialogPrimary)

        tvIcon.text = icon
        tvTitle.text = title
        tvContent.text = content

        val dialog = AlertDialog.Builder(this).setView(dialogView).create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        btnClose.setOnClickListener { dialog.dismiss() }
        if (primaryText != null && onPrimaryClick != null) {
            btnPrimary.visibility = View.VISIBLE
            btnPrimary.text = primaryText
            btnPrimary.setOnClickListener {
                dialog.dismiss()
                onPrimaryClick()
            }
        }
        dialog.show()
    }
}
