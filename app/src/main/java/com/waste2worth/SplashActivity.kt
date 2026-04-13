package com.waste2worth

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.ProgressBar
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class SplashActivity : AppCompatActivity() {
    private val handler  = Handler(Looper.getMainLooper())
    private var progress = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)
        val progressBar = findViewById<ProgressBar>(R.id.progressBar)

        val runnable = object : Runnable {
            override fun run() {
                if (progress <= 100) {
                    progressBar.progress = progress
                    progress += 2
                    handler.postDelayed(this, 50)
                } else {
                    checkSession()
                }
            }
        }
        handler.post(runnable)
    }

    private fun checkSession() {
        val user = FirebaseAuth.getInstance().currentUser
        if (user != null) {
            FirebaseFirestore.getInstance()
                .collection("users")
                .document(user.uid)
                .get()
                .addOnSuccessListener { doc ->
                    when (doc.getString("role")) {
                        "donor"    -> go(DonarDashboardActivity::class.java)
                        "receiver" -> go(ReceiverDashboardActivity::class.java)
                        else       -> go(RoleSelectionActivity::class.java)
                    }
                }
                .addOnFailureListener { go(LoginActivity::class.java) }
        } else {
            go(LoginActivity::class.java)
        }
    }

    private fun go(cls: Class<*>) {
        startActivity(Intent(this, cls).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TASK
        })
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
    }
}