package com.example.zayugcuts

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.os.Build
import android.util.Log

import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class ZayugFirebaseMessagingService : FirebaseMessagingService() {

    companion object {

        const val CHANNEL_ID = "zayug_appointments"
        private const val CHANNEL_NAME = "Appointment Notifications"

        private const val DEVICE_DOCUMENT = "owner_android"
        private const val TAG = "ZayugFCM"

        fun createNotificationChannel(context: Context) {

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {

                    description =
                        "New bookings, cancellations and appointment updates."

                    enableVibration(true)
                    setShowBadge(true)
                }

                context.getSystemService(
                    NotificationManager::class.java
                )?.createNotificationChannel(channel)
            }
        }
    }

    // =====================================================
    // NEW OR REFRESHED FIREBASE TOKEN
    // =====================================================

    override fun onNewToken(token: String) {
        super.onNewToken(token)

        getSharedPreferences("zayug_fcm", Context.MODE_PRIVATE)
            .edit()
            .putString("fcm_token", token)
            .apply()

        registerOwnerToken(token)
    }

    // =====================================================
    // REGISTER TOKEN IN FIRESTORE
    // =====================================================

    private fun registerOwnerToken(token: String) {

        val user = FirebaseAuth.getInstance().currentUser ?: return

        val device = hashMapOf<String, Any>(

            "deviceId" to DEVICE_DOCUMENT,

            "platform" to "android",

            "deviceName" to
                    "${Build.MANUFACTURER} ${Build.MODEL}".trim(),

            "fcmToken" to token,

            "ownerUid" to user.uid,

            "ownerEmail" to user.email.orEmpty(),

            "active" to true,

            "updatedAt" to FieldValue.serverTimestamp()
        )

        FirebaseFirestore.getInstance()
            .collection("adminDevices")
            .document(DEVICE_DOCUMENT)
            .set(device, SetOptions.merge())
            .addOnSuccessListener {

                Log.i(
                    TAG,
                    "Android FCM token registered in Firestore."
                )
            }
            .addOnFailureListener { error ->

                Log.e(
                    TAG,
                    "Unable to register FCM token.",
                    error
                )
            }
    }

    // =====================================================
    // RECEIVE NOTIFICATION
    // =====================================================

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)

        val event = message.data["event"].orEmpty()

        val title = message.notification?.title
            ?: when (event) {

                "appointment_cancelled" ->
                    "Appointment Cancelled · Zayug Cuts"

                "new_appointment" ->
                    "New Appointment · Zayug Cuts"

                else ->
                    "Zayug Cuts · Booking Update"
            }

        val body = message.notification?.body
            ?: buildNotificationBody(message.data)

        showNotification(title, body, message.data)
    }

    // =====================================================
    // NOTIFICATION BODY
    // =====================================================

    private fun buildNotificationBody(
        data: Map<String, String>
    ): String {

        val customer = data["customerName"]
            ?: "A customer"

        val service = data["service"]
            ?: "appointment"

        val date = data["appointmentDate"].orEmpty()
        val time = data["appointmentTime"].orEmpty()

        val action = if (
            data["event"] == "appointment_cancelled"
        ) {
            "cancelled"
        } else {
            "booked"
        }

        return buildString {

            append(customer)
            append(" ")
            append(action)
            append(" ")
            append(service)

            if (date.isNotBlank()) {
                append(" on ")
                append(date)
            }

            if (time.isNotBlank()) {
                append(" at ")
                append(time)
            }

            append(".")
        }
    }

    // =====================================================
    // SHOW ANDROID NOTIFICATION
    // =====================================================

    private fun showNotification(
        title: String,
        body: String,
        data: Map<String, String>
    ) {

        createNotificationChannel(this)

        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {

            Log.w(
                TAG,
                "Notification permission is not granted."
            )

            return
        }

        val notificationManager =
            NotificationManagerCompat.from(this)

        if (!notificationManager.areNotificationsEnabled()) {
            Log.w(TAG, "Notifications are disabled.")
            return
        }

        val notificationId =
            (System.currentTimeMillis() % Int.MAX_VALUE).toInt()

        val launchIntent = Intent(
            this,
            MainActivity::class.java
        ).apply {

            flags =
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP

            putExtra(
                "current_destination",
                MainActivity.DEST_BOOKINGS
            )

            putExtra(
                "zayug_push_booking_id",
                data["bookingId"].orEmpty()
            )
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(
            this,
            CHANNEL_ID
        )
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(body)
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setSound(
                RingtoneManager.getDefaultUri(
                    RingtoneManager.TYPE_NOTIFICATION
                )
            )
            .build()

        try {

            notificationManager.notify(
                notificationId,
                notification
            )

            Log.i(
                TAG,
                "Notification displayed: $title"
            )

        } catch (error: SecurityException) {

            Log.e(
                TAG,
                "Android rejected the notification.",
                error
            )
        }
    }
}
