package com.waste2worth

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<CardView>(R.id.cardDonar).setOnClickListener {
            startActivity(Intent(this, DonorRegistrationActivity::class.java))
        }

        findViewById<CardView>(R.id.cardReceiver).setOnClickListener {
            startActivity(Intent(this, ReceiverRegistrationActivity::class.java))
        }
    }
}