
package com.example.zayugcuts

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.firebase.auth.FirebaseAuthException

import com.google.firebase.auth.FirebaseAuth

import org.json.JSONObject

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class Login : AppCompatActivity() {

    private lateinit var etOwnerPin: EditText
    private lateinit var btnLogin: Button
    private lateinit var cbRememberDevice: CheckBox
    private lateinit var progressLogin: ProgressBar
    private lateinit var tvLoginMessage: TextView

    private lateinit var firebaseAuth: FirebaseAuth

    private val executor = Executors.newSingleThreadExecutor()

    private val preferences by lazy {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
    }

    companion object {

        private const val APPS_SCRIPT_WEB_APP_URL =
            "https://script.google.com/macros/s/AKfycbzgPWj5Bcv6ngYQOZovHyn7Q--PUGLEqm_rJjzA7dZugcwhPMf3u6GOY_aG1yVOLLEQ/exec"

        const val PREFS_NAME = "zayug_owner_session"
        const val KEY_OWNER_TOKEN = "owner_token"
        const val KEY_REMEMBER_DEVICE = "remember_device"
        const val EXTRA_OWNER_TOKEN = "extra_owner_token"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()
        setContentView(R.layout.activity_login)

        firebaseAuth = FirebaseAuth.getInstance()

        setupWindowInsets()
        initializeViews()
        setupLoginButton()

        cbRememberDevice.isChecked =
            preferences.getBoolean(KEY_REMEMBER_DEVICE, false)

        checkSavedSession()
    }

    // ---------------------------------------------------------
    // WINDOW INSETS
    // ---------------------------------------------------------

    private fun setupWindowInsets() {

        val root = findViewById<View>(android.R.id.content)

        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->

            val systemBars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars()
            )

            view.setPadding(
                systemBars.left,
                systemBars.top,
                systemBars.right,
                systemBars.bottom
            )

            insets
        }
    }

    // ---------------------------------------------------------
    // INITIALIZE VIEWS
    // ---------------------------------------------------------

    private fun initializeViews() {

        etOwnerPin = findViewById(R.id.etOwnerPin)
        btnLogin = findViewById(R.id.btnLogin)
        cbRememberDevice = findViewById(R.id.cbRememberDevice)
        progressLogin = findViewById(R.id.progressLogin)
        tvLoginMessage = findViewById(R.id.tvLoginMessage)
    }

    // ---------------------------------------------------------
    // LOGIN BUTTON
    // ---------------------------------------------------------

    private fun setupLoginButton() {

        btnLogin.setOnClickListener {
            performLogin()
        }

    }

    // ---------------------------------------------------------
    // OWNER LOGIN
    // ---------------------------------------------------------

    private fun performLogin() {

        val pin = etOwnerPin.text.toString().trim()

        if (pin.isEmpty()) {
            etOwnerPin.error = "Please enter your Owner PIN."
            etOwnerPin.requestFocus()
            return
        }

        val ownerEmail = getString(
            R.string.firebase_owner_email
        ).trim()

        if (ownerEmail.isBlank()) {
            showMessage("Firebase owner email is not configured.")
            return
        }

        setLoading(true)
        showMessage("Verifying your Owner PIN...")

        executor.execute {

            try {

                // First authenticate using the existing Apps Script backend.
                val request = JSONObject().apply {
                    put("action", "login")
                    put("pin", pin)
                }

                val response = postToAppsScript(request)

                if (!response.optBoolean("success", false)) {
                    throw IOException(
                        response.optString(
                            "message",
                            "Incorrect Owner PIN."
                        )
                    )
                }

                val token = response.optString("token", "")

                if (token.isBlank()) {
                    throw IOException(
                        "The server did not return a valid owner session."
                    )
                }

                runOnUiThread {

                    showMessage("Authenticating your Firebase account...")

                    // Second authenticate using Firebase Authentication.
                    authenticateFirebase(
                        ownerEmail,
                        pin,
                        token
                    )
                }

            } catch (error: Exception) {

                runOnUiThread {
                    setLoading(false)

                    showMessage(
                        error.localizedMessage
                            ?: "Unable to sign in. Please try again."
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------
    // FIREBASE AUTHENTICATION
    // ---------------------------------------------------------

    private fun authenticateFirebase(
        ownerEmail: String,
        ownerPassword: String,
        appsScriptToken: String
    ) {

        firebaseAuth.signInWithEmailAndPassword(
            ownerEmail,
            ownerPassword
        ).addOnCompleteListener(this) { task ->

            if (task.isSuccessful && firebaseAuth.currentUser != null) {

                val firebaseUser = firebaseAuth.currentUser

                if (!firebaseUser?.email.equals(ownerEmail, ignoreCase = true)) {

                    firebaseAuth.signOut()
                    revokeAppsScriptSession(appsScriptToken)

                    setLoading(false)
                    showMessage("The authenticated Firebase account does not match the owner account.")
                    return@addOnCompleteListener
                }

                saveSession(appsScriptToken)

                etOwnerPin.text?.clear()

                openDashboard(appsScriptToken)

            } else {

                val error = task.exception

                android.util.Log.e(
                    "ZayugCutsLogin",
                    "Firebase authentication failed",
                    error
                )

                firebaseAuth.signOut()
                revokeAppsScriptSession(appsScriptToken)

                setLoading(false)

                val errorCode =
                    (error as? FirebaseAuthException)?.errorCode
                        ?: "UNKNOWN_ERROR"

                val errorMessage =
                    error?.localizedMessage
                        ?: "Unknown Firebase authentication error."

                showMessage(
                    "Firebase Error: $errorCode\n$errorMessage"
                )
            }
        }
    }

    // ---------------------------------------------------------
    // RESTORE SAVED SESSION
    // ---------------------------------------------------------

    private fun checkSavedSession() {

        val remember = preferences.getBoolean(
            KEY_REMEMBER_DEVICE,
            false
        )

        val savedToken = preferences.getString(
            KEY_OWNER_TOKEN,
            null
        )

        if (!remember || savedToken.isNullOrBlank()) {

            clearSession()

            return
        }

        val currentUser = firebaseAuth.currentUser

        val ownerEmail = getString(
            R.string.firebase_owner_email
        ).trim()

        if (
            currentUser == null ||
            !currentUser.email.equals(ownerEmail, ignoreCase = true)
        ) {

            clearSession()

            showMessage(
                "Your Firebase session is unavailable. Please sign in again."
            )

            return
        }

        setLoading(true)
        showMessage("Checking your saved owner session...")

        executor.execute {

            try {

                val request = JSONObject().apply {
                    put("action", "getData")
                    put("token", savedToken)
                }

                val response = postToAppsScript(request)

                runOnUiThread {

                    if (response.optBoolean("success", false)) {

                        openDashboard(savedToken)

                    } else {

                        clearSession()
                        setLoading(false)

                        showMessage(
                            "Your owner session has expired. Please sign in again."
                        )
                    }
                }

            } catch (error: Exception) {

                runOnUiThread {

                    setLoading(false)

                    showMessage(
                        "Unable to verify your saved session. Check your internet connection."
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------
    // APPS SCRIPT API
    // ---------------------------------------------------------

    private fun postToAppsScript(
        request: JSONObject
    ): JSONObject {

        val connection = URL(
            APPS_SCRIPT_WEB_APP_URL
        ).openConnection() as HttpURLConnection

        try {

            connection.requestMethod = "POST"
            connection.connectTimeout = 15000
            connection.readTimeout = 30000
            connection.doOutput = true
            connection.instanceFollowRedirects = true

            connection.setRequestProperty(
                "Content-Type",
                "application/json; charset=utf-8"
            )

            connection.setRequestProperty(
                "Accept",
                "application/json"
            )

            connection.outputStream.use { output ->

                output.write(
                    request.toString().toByteArray(Charsets.UTF_8)
                )
            }

            val responseCode = connection.responseCode

            val inputStream = if (responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val responseText = inputStream
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                .orEmpty()

            if (responseText.isBlank()) {

                throw IOException(
                    "The Apps Script server returned an empty response. HTTP $responseCode"
                )
            }

            return try {

                JSONObject(responseText)

            } catch (error: Exception) {

                throw IOException(
                    "Invalid Apps Script response. Check your deployment and API configuration."
                )
            }

        } finally {

            connection.disconnect()
        }
    }

    // ---------------------------------------------------------
    // REVOKE APPS SCRIPT SESSION
    // ---------------------------------------------------------

    private fun revokeAppsScriptSession(token: String) {

        executor.execute {

            try {

                val request = JSONObject().apply {
                    put("action", "logout")
                    put("token", token)
                }

                postToAppsScript(request)

            } catch (error: Exception) {

                android.util.Log.e(
                    "ZayugCutsLogin",
                    "Could not revoke the temporary Apps Script session.",
                    error
                )
            }
        }
    }

    // ---------------------------------------------------------
    // SAVE OWNER SESSION
    // ---------------------------------------------------------

    private fun saveSession(token: String) {

        val editor = preferences.edit()

        editor.putBoolean(
            KEY_REMEMBER_DEVICE,
            cbRememberDevice.isChecked
        )

        if (cbRememberDevice.isChecked) {

            editor.putString(
                KEY_OWNER_TOKEN,
                token
            )

        } else {

            editor.remove(KEY_OWNER_TOKEN)
        }

        editor.apply()
    }

    // ---------------------------------------------------------
    // CLEAR OWNER SESSION
    // ---------------------------------------------------------

    private fun clearSession() {

        preferences.edit()
            .remove(KEY_OWNER_TOKEN)
            .putBoolean(KEY_REMEMBER_DEVICE, false)
            .apply()

        cbRememberDevice.isChecked = false

        firebaseAuth.signOut()
    }

    // ---------------------------------------------------------
    // OPEN DASHBOARD
    // ---------------------------------------------------------

    private fun openDashboard(token: String) {

        val intent = Intent(
            this,
            MainActivity::class.java
        ).apply {

            putExtra(
                EXTRA_OWNER_TOKEN,
                token
            )
        }

        startActivity(intent)

        finish()
    }

    // ---------------------------------------------------------
    // LOADING STATE
    // ---------------------------------------------------------

    private fun setLoading(loading: Boolean) {

        progressLogin.visibility =
            if (loading) View.VISIBLE else View.GONE

        btnLogin.isEnabled = !loading
        etOwnerPin.isEnabled = !loading
        cbRememberDevice.isEnabled = !loading
    }

    // ---------------------------------------------------------
    // LOGIN MESSAGE
    // ---------------------------------------------------------

    private fun showMessage(message: String) {

        tvLoginMessage.text = message
        tvLoginMessage.visibility = View.VISIBLE
    }

    // ---------------------------------------------------------
    // ACTIVITY CLEANUP
    // ---------------------------------------------------------

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }
}
