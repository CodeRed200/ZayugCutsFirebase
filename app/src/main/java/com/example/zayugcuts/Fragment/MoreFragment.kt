package com.example.zayugcuts.Fragment

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import com.example.zayugcuts.Login
import com.example.zayugcuts.MainActivity
import com.example.zayugcuts.R
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class MoreFragment : Fragment(R.layout.fragment_more) {

    companion object {
        private const val APPS_SCRIPT_URL =
            "https://script.google.com/macros/s/AKfycbzgPWj5Bcv6ngYQOZovHyn7Q--PUGLEqm_rJjzA7dZugcwhPMf3u6GOY_aG1yVOLLEQ/exec"

        // Facebook Messenger Android package
        private const val MESSENGER_PACKAGE = "com.facebook.orca"

        // Google Play Store package
        private const val PLAY_STORE_PACKAGE = "com.android.vending"
    }

    private lateinit var tvOwnerName: TextView
    private lateinit var tvOwnerInitials: TextView
    private lateinit var logoutButton: Button

    private lateinit var optionServices: View
    private lateinit var optionHairstyles: View
    private lateinit var optionGallery: View
    private lateinit var optionAvailability: View
    private lateinit var optionMessenger: View

    // ---------------------------------------------------------
    // INITIALIZE
    // ---------------------------------------------------------

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        initializeViews(view)
        displayOwnerProfile()
        setupNavigation()
        setupLogout()
    }

    private fun initializeViews(view: View) {

        tvOwnerName = view.findViewById(R.id.tvMoreOwnerName)
        tvOwnerInitials = view.findViewById(R.id.tvMoreOwnerInitials)

        logoutButton = view.findViewById(R.id.btnMoreLogout)

        optionServices = view.findViewById(R.id.optionServices)
        optionHairstyles = view.findViewById(R.id.optionHairstyles)
        optionGallery = view.findViewById(R.id.optionGallery)
        optionAvailability = view.findViewById(R.id.optionAvailability)
        optionMessenger = view.findViewById(R.id.optionMessenger)
    }

    // ---------------------------------------------------------
    // OWNER PROFILE
    // ---------------------------------------------------------

    private fun displayOwnerProfile() {

        val user = FirebaseAuth.getInstance().currentUser

        val ownerName = user?.displayName
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: getString(R.string.more_owner_fallback)

        tvOwnerName.text = ownerName
        tvOwnerInitials.text = getInitials(ownerName)
    }

    private fun getInitials(name: String): String {

        val parts = name.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }

        return when {
            parts.isEmpty() -> "ZC"

            parts.size == 1 ->
                parts[0].take(2).uppercase()

            else ->
                "${parts.first().first()}${parts.last().first()}"
                    .uppercase()
        }
    }

    // ---------------------------------------------------------
    // SHOP NAVIGATION
    // ---------------------------------------------------------

    private fun setupNavigation() {

        val mainActivity = activity as? MainActivity ?: return

        optionServices.setOnClickListener {
            mainActivity.navigateTo(
                MainActivity.DEST_SERVICES
            )
        }

        optionHairstyles.setOnClickListener {
            mainActivity.navigateTo(
                MainActivity.DEST_HAIRSTYLES
            )
        }

        optionGallery.setOnClickListener {
            mainActivity.navigateTo(
                MainActivity.DEST_GALLERY
            )
        }

        optionAvailability.setOnClickListener {
            mainActivity.navigateTo(
                MainActivity.DEST_AVAILABILITY
            )
        }

        optionMessenger.setOnClickListener {
            openFacebookMessages()
        }
    }

    // ---------------------------------------------------------
    // FACEBOOK MESSENGER APP
    // ---------------------------------------------------------

    private fun openFacebookMessages() {

        val appContext = context ?: return

        // Try to launch the installed Messenger application.
        val messengerIntent = try {
            appContext.packageManager.getLaunchIntentForPackage(
                MESSENGER_PACKAGE
            )
        } catch (_: Exception) {
            null
        }

        if (messengerIntent != null) {

            try {
                startActivity(messengerIntent)
                return

            } catch (_: Exception) {
                // Continue to Play Store fallback.
            }
        }

        // Messenger is not installed.
        // Open its Google Play Store listing.
        try {

            val playStoreIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse(
                    "market://details?id=$MESSENGER_PACKAGE"
                )
            ).apply {
                setPackage(PLAY_STORE_PACKAGE)
            }

            startActivity(playStoreIntent)

        } catch (_: Exception) {

            showToast(
                "Facebook Messenger is not installed. Please install it first."
            )
        }
    }

    // ---------------------------------------------------------
    // SIGN OUT
    // ---------------------------------------------------------

    private fun setupLogout() {

        logoutButton.setOnClickListener {
            showLogoutConfirmation()
        }
    }

    private fun showLogoutConfirmation() {

        AlertDialog.Builder(requireContext())
            .setTitle(R.string.more_logout_title)
            .setMessage(R.string.more_logout_message)
            .setNegativeButton(
                R.string.more_logout_cancel,
                null
            )
            .setPositiveButton(
                R.string.more_logout_confirm
            ) { _, _ ->
                performLogout()
            }
            .show()
    }

    private fun performLogout() {

        val context = requireContext()
        val mainActivity = activity as? MainActivity

        // Retrieve Apps Script token before removing it locally.
        val ownerToken = mainActivity
            ?.getAppsScriptOwnerToken()
            .orEmpty()

        // Clear saved Apps Script session.
        context.getSharedPreferences(
            Login.PREFS_NAME,
            android.content.Context.MODE_PRIVATE
        ).edit()
            .remove(Login.KEY_OWNER_TOKEN)
            .apply()

        // Attempt to invalidate Apps Script session remotely.
        if (ownerToken.isNotBlank()) {
            revokeAppsScriptSession(ownerToken)
        }

        // Sign out Firebase owner account.
        FirebaseAuth.getInstance().signOut()

        // Return to Login and clear dashboard back stack.
        val loginIntent = Intent(
            context,
            Login::class.java
        ).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TASK
        }

        startActivity(loginIntent)

        requireActivity().finish()
    }

    // ---------------------------------------------------------
    // APPS SCRIPT SESSION REVOCATION
    // ---------------------------------------------------------

    private fun revokeAppsScriptSession(token: String) {

        Thread {

            var connection: HttpURLConnection? = null

            try {

                connection = URL(APPS_SCRIPT_URL)
                    .openConnection() as HttpURLConnection

                connection.requestMethod = "POST"
                connection.connectTimeout = 10000
                connection.readTimeout = 10000
                connection.doOutput = true

                connection.setRequestProperty(
                    "Content-Type",
                    "application/json; charset=UTF-8"
                )

                val requestBody = JSONObject()
                    .put("action", "logout")
                    .put("token", token)
                    .toString()

                connection.outputStream.use { output ->

                    output.write(
                        requestBody.toByteArray(Charsets.UTF_8)
                    )

                    output.flush()
                }

                val responseCode = connection.responseCode

                val responseStream =
                    if (responseCode in 200..299) {
                        connection.inputStream
                    } else {
                        connection.errorStream
                    }

                responseStream?.use {
                    it.readBytes()
                }

            } catch (_: Exception) {

                // Local Firebase and saved-session logout still proceeds
                // even when the network is unavailable.

            } finally {

                connection?.disconnect()
            }

        }.start()
    }

    // ---------------------------------------------------------
    // HELPERS
    // ---------------------------------------------------------

    private fun showToast(message: String) {

        if (!isAdded) return

        Toast.makeText(
            requireContext(),
            message,
            Toast.LENGTH_SHORT
        ).show()
    }
}