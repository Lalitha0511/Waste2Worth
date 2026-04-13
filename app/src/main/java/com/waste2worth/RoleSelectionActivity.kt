package com.waste2worth

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

class RoleSelectionActivity : AppCompatActivity() {

    private val auth = FirebaseAuth.getInstance()
    private val db   = FirebaseFirestore.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_role_selection)

        findViewById<CardView>(R.id.cardDonar).setOnClickListener {
            saveRoleAndGo("donor")
        }
        findViewById<CardView>(R.id.cardReceiver).setOnClickListener {
            saveRoleAndGo("receiver")
        }
    }

    private fun saveRoleAndGo(role: String) {
        val uid = auth.currentUser?.uid
        if (uid != null) {
            // Use set with merge so it works even if the document doesn't exist yet
            db.collection("users").document(uid)
                .set(mapOf("role" to role, "uid" to uid), SetOptions.merge())
                .addOnCompleteListener {
                    navigateTo(role)
                }
        } else {
            navigateTo(role)
        }
    }

    private fun navigateTo(role: String) {
        val dest = if (role == "donor")
            DonorRegistrationActivity::class.java
        else
            ReceiverRegistrationActivity::class.java
        startActivity(Intent(this, dest))
    }
}
