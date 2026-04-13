package com.waste2worth

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class EditProfileActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_edit_profile)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        val etName = findViewById<EditText>(R.id.etEditName)
        val etOrg = findViewById<EditText>(R.id.etEditOrg)
        val etPhone = findViewById<EditText>(R.id.etEditPhone)
        val etAddress = findViewById<EditText>(R.id.etEditAddress)
        val btnUpdate = findViewById<Button>(R.id.btnUpdateProfile)

        val uid = auth.currentUser?.uid
        if (uid != null) {
            // Pre-fill data
            db.collection("users").document(uid).get()
                .addOnSuccessListener { doc ->
                    if (doc.exists()) {
                        etName.setText(doc.getString("name"))
                        etOrg.setText(doc.getString("organisationName") ?: doc.getString("orgName"))
                        etPhone.setText(doc.getString("phone"))
                        etAddress.setText(doc.getString("address"))
                    }
                }
        }

        btnUpdate.setOnClickListener {
            val name = etName.text.toString().trim()
            val org = etOrg.text.toString().trim()
            val phone = etPhone.text.toString().trim()
            val address = etAddress.text.toString().trim()

            if (name.isEmpty() || org.isEmpty() || phone.isEmpty() || address.isEmpty()) {
                Toast.makeText(this, "Please fill all fields", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (uid != null) {
                val updates = hashMapOf<String, Any>(
                    "name" to name,
                    "orgName" to org,
                    "organisationName" to org,
                    "phone" to phone,
                    "address" to address
                )

                db.collection("users").document(uid).update(updates)
                    .addOnSuccessListener {
                        Toast.makeText(this, "Profile updated successfully", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                    .addOnFailureListener { e ->
                        Toast.makeText(this, "Update failed: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
            }
        }
    }
}
