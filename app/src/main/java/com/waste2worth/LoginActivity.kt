package com.waste2worth

import android.content.Intent
import android.os.Bundle
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.util.Patterns
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore

class LoginActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var googleClient: GoogleSignInClient
    private var showPassword = false

    companion object { private const val RC_GOOGLE = 9001 }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        auth = FirebaseAuth.getInstance()
        db   = FirebaseFirestore.getInstance()

        // Google Sign-In setup
        val gso = GoogleSignInOptions
            .Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(getString(R.string.default_web_client_id))
            .requestEmail()
            .build()
        googleClient = GoogleSignIn.getClient(this, gso)

        val etEmail    = findViewById<EditText>(R.id.etEmail)
        val etPassword = findViewById<EditText>(R.id.etPassword)
        val btnLogin   = findViewById<Button>(R.id.btnLogin)
        val btnGoogle  = findViewById<LinearLayout>(R.id.btnGoogleSignIn)
        val tvRegister = findViewById<TextView>(R.id.tvRegister)
        val tvEye      = findViewById<TextView>(R.id.tvPasswordToggle)

        tvEye.setOnClickListener {
            showPassword = !showPassword
            etPassword.transformationMethod =
                if (showPassword) HideReturnsTransformationMethod.getInstance()
                else PasswordTransformationMethod.getInstance()
            tvEye.text = if (showPassword) "🙈" else "👁️"
            etPassword.setSelection(etPassword.text.length)
        }

        btnLogin.setOnClickListener {
            val email = etEmail.text.toString().trim()
            val pwd   = etPassword.text.toString().trim()

            // Better validation
            if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                etEmail.error = "Enter a valid email"
                return@setOnClickListener
            }
            if (pwd.length < 6) {
                etPassword.error = "Password must be at least 6 characters"
                return@setOnClickListener
            }

            btnLogin.isEnabled = false
            btnLogin.text      = "Logging in..."

            auth.signInWithEmailAndPassword(email, pwd)
                .addOnCompleteListener { task ->
                    btnLogin.isEnabled = true
                    btnLogin.text      = "Login"
                    if (task.isSuccessful) {
                        navigateByRole(auth.currentUser!!.uid)
                    } else {
                        handleManualLoginFailure(email, pwd, task.exception)
                    }
                }
        }

        btnGoogle.setOnClickListener {
            googleClient.signOut().addOnCompleteListener {
                @Suppress("DEPRECATION")
                startActivityForResult(googleClient.signInIntent, RC_GOOGLE)
            }
        }

        tvRegister.setOnClickListener {
            startActivity(Intent(this, RoleSelectionActivity::class.java))
        }
    }

    private fun showRegisterDialog(email: String, pwd: String) {
        AlertDialog.Builder(this)
            .setTitle("Account Not Found")
            .setMessage("No account for $email\n\nCreate one?")
            .setPositiveButton("Register") { _, _ ->
                getSharedPreferences("w2w_prefs", MODE_PRIVATE).edit()
                    .putString("temp_email", email)
                    .putString("temp_pwd", pwd).apply()
                startActivity(Intent(this, RoleSelectionActivity::class.java))
            }
            .setNegativeButton("Cancel", null).show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == RC_GOOGLE) {
            try {
                val acc = GoogleSignIn.getSignedInAccountFromIntent(data).getResult(ApiException::class.java)
                val credential = GoogleAuthProvider.getCredential(acc.idToken, null)
                auth.signInWithCredential(credential)
                    .addOnCompleteListener { task ->
                        if (task.isSuccessful) {
                            val uid = auth.currentUser!!.uid
                            val name = auth.currentUser!!.displayName ?: ""
                            val email = auth.currentUser!!.email ?: ""
                            
                            getSharedPreferences("w2w_prefs", MODE_PRIVATE).edit()
                                .putString("google_name", name)
                                .putString("google_email", email)
                                .apply()

                            navigateByRole(uid)
                        } else {
                            Toast.makeText(this, "Google Sign-In Failed: ${task.exception?.message}", Toast.LENGTH_LONG).show()
                        }
                    }
            } catch (e: ApiException) {
                Toast.makeText(this, "Google Error: ${e.statusCode}. Check your SHA-1 in Firebase Console.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun handleManualLoginFailure(email: String, pwd: String, error: Exception?) {
        val err = error?.message.orEmpty()
        val errUpper = err.uppercase()

        if (error is FirebaseAuthInvalidUserException ||
            err.contains("no user", ignoreCase = true) ||
            errUpper.contains("USER_NOT_FOUND") ||
            errUpper.contains("NOT_FOUND")
        ) {
            showRegisterDialog(email, pwd)
            return
        }

        if (error is FirebaseAuthInvalidCredentialsException ||
            errUpper.contains("INVALID_LOGIN_CREDENTIALS")
        ) {
            auth.fetchSignInMethodsForEmail(email)
                .addOnSuccessListener { result ->
                    val methods = result.signInMethods ?: emptyList()
                    val hasGoogleOnly =
                        methods.contains(GoogleAuthProvider.GOOGLE_SIGN_IN_METHOD) &&
                                !methods.contains(EmailAuthProvider.EMAIL_PASSWORD_SIGN_IN_METHOD)

                    when {
                        hasGoogleOnly -> {
                            Toast.makeText(
                                this,
                                "This account was created with Google. Please use Google Sign-In.",
                                Toast.LENGTH_LONG
                            ).show()
                        }

                        methods.isEmpty() -> showRegisterDialog(email, pwd)

                        else -> {
                            Toast.makeText(
                                this,
                                "Incorrect email or password.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
                .addOnFailureListener {
                    Toast.makeText(this, "Incorrect email or password.", Toast.LENGTH_LONG).show()
                }
            return
        }

        Toast.makeText(
            this,
            "Login error: ${if (err.isBlank()) "Unknown error" else err}",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun navigateByRole(uid: String) {
        db.collection("users").document(uid).get()
            .addOnSuccessListener { doc ->
                if (doc.exists() && doc.contains("role")) {
                    val role = doc.getString("role")
                    val intent = if (role == "donor") {
                        Intent(this, DonarDashboardActivity::class.java)
                    } else {
                        Intent(this, ReceiverDashboardActivity::class.java)
                    }
                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    startActivity(intent)
                    finish()
                } else {
                    val intent = Intent(this, RoleSelectionActivity::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    startActivity(intent)
                    finish()
                }
            }
            .addOnFailureListener {
                startActivity(Intent(this, RoleSelectionActivity::class.java))
                finish()
            }
    }
}
