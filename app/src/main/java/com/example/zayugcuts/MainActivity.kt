
package com.example.zayugcuts

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging

import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment

import com.example.zayugcuts.Fragment.*

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot

import java.text.SimpleDateFormat
import java.util.Date
import java.util.LinkedHashSet
import java.util.Locale
import java.util.TimeZone

// =========================================================
// FIRESTORE BOOKING MODEL
// =========================================================

data class ZayugBooking(
    val documentId: String = "",
    val bookingId: String = "",
    val customerName: String = "",
    val phoneNumber: String = "",
    val email: String = "",
    val service: String = "",
    val pricePHP: Double = 0.0,
    val appointmentDate: String = "",
    val appointmentTime: String = "",
    val notes: String = "",
    val status: String = "Pending confirmation",
    val haircutStyle: String = "",
    val rowNumber: Int = 0,
    val submittedAt: Timestamp? = null
)

// =========================================================
// FIRESTORE BOOKING EVENT MODEL
// =========================================================

data class ZayugBookingEvent(
    val documentId: String = "",
    val eventId: String = "",
    val eventType: String = "",
    val bookingId: String = "",
    val customerName: String = "",
    val service: String = "",
    val pricePHP: Double = 0.0,
    val appointmentDate: String = "",
    val appointmentTime: String = "",
    val status: String = "",
    val haircutStyle: String = "",
    val source: String = "",
    val createdAt: Timestamp? = null
)

// =========================================================
// MAIN ACTIVITY
// =========================================================

class MainActivity : AppCompatActivity() {

    companion object {

        private const val TAG = "ZayugCuts"
        private const val AUTH_TAG = "ZayugFirebaseAuth"
        private const val NOTIFICATION_TAG = "ZayugNotifications"

        private const val KEY_DESTINATION = "current_destination"

        private const val NOTIFICATION_CHANNEL_ID =
            "zayug_appointments"

        private const val NOTIFICATION_CHANNEL_NAME =
            "Zayug Cuts Booking Alerts"

        private const val MAX_REMEMBERED_NOTIFICATION_KEYS = 250

        const val DEST_OVERVIEW = "overview"
        const val DEST_BOOKINGS = "bookings"
        const val DEST_CALENDAR = "calendar"
        const val DEST_MORE = "more"

        const val DEST_SERVICES = "services"
        const val DEST_HAIRSTYLES = "hairstyles"
        const val DEST_GALLERY = "gallery"
        const val DEST_AVAILABILITY = "availability"

        private val VALID_DESTINATIONS = setOf(
            DEST_OVERVIEW,
            DEST_BOOKINGS,
            DEST_CALENDAR,
            DEST_MORE,
            DEST_SERVICES,
            DEST_HAIRSTYLES,
            DEST_GALLERY,
            DEST_AVAILABILITY
        )
    }

    // =====================================================
    // FIREBASE
    // =====================================================

    private lateinit var firebaseAuth: FirebaseAuth
    private lateinit var firestoreDb: FirebaseFirestore

    private var bookingsListener: ListenerRegistration? = null
    private var bookingEventsListener: ListenerRegistration? = null

    private var latestBookings: List<ZayugBooking> = emptyList()
    private var latestBookingEvents: List<ZayugBookingEvent> = emptyList()

    private var ownerSessionToken = ""

    private var isFirestoreConnected = false

    private var bookingSummary = "Connecting to Cloud Firestore..."
    private var latestEventSummary = "No recent booking activity."

    private var isActivityStarted = false
    private var isAuthCheckInProgress = false
    private var areFirestoreListenersStarted = false

    private var listenerGeneration = 0

    // =====================================================
    // NOTIFICATION STATE
    // =====================================================

    // The first SERVER snapshot establishes a baseline.
    // Existing bookings must not generate old notifications.

    private var bookingEventsInitialSnapshotReceived = false

    // Prevent duplicate notifications while this Activity exists.

    private val notifiedEventKeys = LinkedHashSet<String>()

    // Android notification permission launcher.

    private val notificationPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->

            Log.i(
                NOTIFICATION_TAG,
                "Notification permission granted: $granted"
            )

            if (!granted) {
                Log.w(
                    NOTIFICATION_TAG,
                    "Notifications are disabled. Enable them in Android settings."
                )
            }
        }

    // =====================================================
    // HEADER
    // =====================================================

    private lateinit var tvPageTitle: TextView
    private lateinit var tvPageSubtitle: TextView

    // =====================================================
    // NAVIGATION CONTAINERS
    // =====================================================

    private lateinit var navHome: LinearLayout
    private lateinit var navBookings: LinearLayout
    private lateinit var navCalendar: LinearLayout
    private lateinit var navMore: LinearLayout

    // =====================================================
    // NAVIGATION ICONS
    // =====================================================

    private lateinit var iconHome: TextView
    private lateinit var iconBookings: TextView
    private lateinit var iconCalendar: TextView
    private lateinit var iconMore: TextView

    // =====================================================
    // NAVIGATION LABELS
    // =====================================================

    private lateinit var labelHome: TextView
    private lateinit var labelBookings: TextView
    private lateinit var labelCalendar: TextView
    private lateinit var labelMore: TextView

    // =====================================================
    // NAVIGATION STATE
    // =====================================================

    private var currentDestination = DEST_OVERVIEW

    // =====================================================
    // ACTIVITY CREATION
    // =====================================================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        firebaseAuth = FirebaseAuth.getInstance()
        firestoreDb = FirebaseFirestore.getInstance()

        if (!verifyOwnerAuthentication()) {
            return
        }

        ownerSessionToken =
            intent.getStringExtra(Login.EXTRA_OWNER_TOKEN)
                ?: getSharedPreferences(
                    Login.PREFS_NAME,
                    MODE_PRIVATE
                ).getString(
                    Login.KEY_OWNER_TOKEN,
                    ""
                ).orEmpty()

        setupWindowInsets()
        initializeViews()
        setupBottomNavigation()
        setupBackNavigation()

        // Open requested page when launched from a notification.

        currentDestination =
            savedInstanceState?.getString(KEY_DESTINATION)
                ?: intent.getStringExtra(KEY_DESTINATION)
                        ?: DEST_OVERVIEW

        if (!isValidDestination(currentDestination)) {
            currentDestination = DEST_OVERVIEW
        }

        updateHeader(currentDestination)
        updateBottomNavigation(currentDestination)

        val existingFragment =
            supportFragmentManager.findFragmentById(
                R.id.fragmentContainer
            )

        if (savedInstanceState == null || existingFragment == null) {
            navigateTo(currentDestination)
        }

        // Prepare Android notification channel and permission.

        createNotificationChannel()
        requestNotificationPermissionIfNeeded()

        Log.d(TAG, "MainActivity created.")
    }



// =====================================================
// REGISTER OWNER DEVICE FOR PUSH NOTIFICATIONS
// =====================================================


    private fun registerOwnerFcmToken() {

        val user = firebaseAuth.currentUser

        if (user == null) {
            Log.e(
                "ZayugFCM",
                "REGISTRATION FAILED: No Firebase user is signed in."
            )
            return
        }

        Log.i(
            "ZayugFCM",
            "Starting FCM registration. Owner UID: ${user.uid}"
        )

        FirebaseMessaging.getInstance().token
            .addOnCompleteListener { task ->

                if (!task.isSuccessful) {
                    Log.e(
                        "ZayugFCM",
                        "TOKEN GENERATION FAILED.",
                        task.exception
                    )
                    return@addOnCompleteListener
                }

                val token = task.result?.trim().orEmpty()

                if (token.isBlank()) {
                    Log.e(
                        "ZayugFCM",
                        "REGISTRATION FAILED: Firebase returned an empty token."
                    )
                    return@addOnCompleteListener
                }

                Log.i(
                    "ZayugFCM",
                    "FCM TOKEN GENERATED SUCCESSFULLY: ${token.take(12)}..."
                )

                val device = hashMapOf<String, Any>(
                    "deviceId" to "owner_android",
                    "platform" to "android",
                    "deviceName" to
                            "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                    "fcmToken" to token,
                    "ownerUid" to user.uid,
                    "ownerEmail" to user.email.orEmpty(),
                    "active" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )

                Log.d(
                    "ZayugFCM",
                    "Saving FCM token to adminDevices/owner_android..."
                )

                firestoreDb
                    .collection("adminDevices")
                    .document("owner_android")
                    .set(device, SetOptions.merge())
                    .addOnSuccessListener {

                        Log.i(
                            "ZayugFCM",
                            "SUCCESS: FCM TOKEN SAVED TO FIRESTORE."
                        )

                    }
                    .addOnFailureListener { error ->

                        Log.e(
                            "ZayugFCM",
                            "FIRESTORE REGISTRATION FAILED: ${error.localizedMessage}",
                            error
                        )
                    }
            }
    }



    // =====================================================
    // OWNER AUTHENTICATION
    // =====================================================

    private fun verifyOwnerAuthentication(): Boolean {

        val currentUser = firebaseAuth.currentUser

        val expectedOwnerEmail =
            getString(R.string.firebase_owner_email).trim()

        if (currentUser == null) {

            Log.e(
                AUTH_TAG,
                "No Firebase user is currently signed in."
            )

            openLogin()
            return false
        }

        val actualEmail = currentUser.email.orEmpty().trim()

        Log.d(
            AUTH_TAG,
            "Firebase user detected. Email: $actualEmail, UID: ${currentUser.uid}"
        )

        if (
            expectedOwnerEmail.isBlank() ||
            !actualEmail.equals(
                expectedOwnerEmail,
                ignoreCase = true
            )
        ) {

            Log.e(
                AUTH_TAG,
                "Owner email mismatch. Expected: $expectedOwnerEmail, Actual: $actualEmail"
            )

            firebaseAuth.signOut()

            Toast.makeText(
                this,
                "Unauthorized owner account. Please sign in again.",
                Toast.LENGTH_LONG
            ).show()

            openLogin()
            return false
        }

        Log.i(
            AUTH_TAG,
            "Owner account email check passed."
        )

        return true
    }

    // =====================================================
    // FIRESTORE ACCESS FOR FRAGMENTS
    // =====================================================

    fun getFirestoreInstance(): FirebaseFirestore {
        return firestoreDb
    }

    fun getCurrentOwnerUid(): String? {
        return firebaseAuth.currentUser?.uid
    }

    fun getCurrentOwnerEmail(): String {
        return firebaseAuth.currentUser?.email.orEmpty()
    }

    fun getAppsScriptOwnerToken(): String {
        return ownerSessionToken
    }

    fun isFirebaseConnected(): Boolean {
        return isFirestoreConnected
    }

    fun getBookingSummary(): String {
        return bookingSummary
    }

    fun getLatestEventSummary(): String {
        return latestEventSummary
    }

    fun getLatestBookings(): List<ZayugBooking> {
        return latestBookings.toList()
    }

    fun getLatestBookingEvents(): List<ZayugBookingEvent> {
        return latestBookingEvents.toList()
    }

    // =====================================================
    // WINDOW INSETS
    // =====================================================

    private fun setupWindowInsets() {

        val root = findViewById<View>(R.id.main)

        val initialLeft = root.paddingLeft
        val initialTop = root.paddingTop
        val initialRight = root.paddingRight
        val initialBottom = root.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->

            val systemBars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars()
            )

            view.setPadding(
                initialLeft + systemBars.left,
                initialTop + systemBars.top,
                initialRight + systemBars.right,
                initialBottom + systemBars.bottom
            )

            insets
        }
    }

    // =====================================================
    // INITIALIZE VIEWS
    // =====================================================

    private fun initializeViews() {

        tvPageTitle = findViewById(R.id.tvPageTitle)
        tvPageSubtitle = findViewById(R.id.tvPageSubtitle)

        navHome = findViewById(R.id.navHome)
        navBookings = findViewById(R.id.navBookings)
        navCalendar = findViewById(R.id.navCalendar)
        navMore = findViewById(R.id.navMore)

        iconHome = findViewById(R.id.iconHome)
        iconBookings = findViewById(R.id.iconBookings)
        iconCalendar = findViewById(R.id.iconCalendar)
        iconMore = findViewById(R.id.iconMore)

        labelHome = findViewById(R.id.labelHome)
        labelBookings = findViewById(R.id.labelBookings)
        labelCalendar = findViewById(R.id.labelCalendar)
        labelMore = findViewById(R.id.labelMore)
    }

    // =====================================================
    // BOTTOM NAVIGATION
    // =====================================================

    private fun setupBottomNavigation() {

        navHome.setOnClickListener {
            navigateTo(DEST_OVERVIEW)
        }

        navBookings.setOnClickListener {
            navigateTo(DEST_BOOKINGS)
        }

        navCalendar.setOnClickListener {
            navigateTo(DEST_CALENDAR)
        }

        navMore.setOnClickListener {
            navigateTo(DEST_MORE)
        }
    }

    // =====================================================
    // PUBLIC NAVIGATION
    // =====================================================

    fun navigateTo(destination: String) {

        val target = destination.trim().lowercase(Locale.ROOT)

        if (!isValidDestination(target)) return
        if (supportFragmentManager.isStateSaved) return

        val existingFragment =
            supportFragmentManager.findFragmentById(
                R.id.fragmentContainer
            )

        if (
            currentDestination == target &&
            existingFragment != null
        ) {
            updateHeader(target)
            updateBottomNavigation(target)
            return
        }

        val fragment = createFragment(target)

        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(
                R.id.fragmentContainer,
                fragment,
                target
            )
            .commit()

        currentDestination = target

        updateHeader(target)
        updateBottomNavigation(target)
    }

    // =====================================================
    // OPEN DESTINATION FROM NOTIFICATION
    // =====================================================

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)

        setIntent(intent)

        val destination =
            intent.getStringExtra(KEY_DESTINATION)
                ?: return

        if (isValidDestination(destination)) {
            navigateTo(destination)
        }
    }

    // =====================================================
    // FRAGMENT FACTORY
    // =====================================================

    private fun createFragment(destination: String): Fragment {

        return when (destination) {

            DEST_OVERVIEW -> OverviewFragment()
            DEST_BOOKINGS -> BookingsFragment()
            DEST_CALENDAR -> CalendarFragment()
            DEST_MORE -> MoreFragment()
            DEST_SERVICES -> ServicesFragment()
            DEST_HAIRSTYLES -> HairstylesFragment()
            DEST_GALLERY -> GalleryFragment()
            DEST_AVAILABILITY -> AvailabilityFragment()

            else -> OverviewFragment()
        }
    }

    // =====================================================
    // VALIDATE DESTINATION
    // =====================================================

    private fun isValidDestination(destination: String): Boolean {
        return destination in VALID_DESTINATIONS
    }

    // =====================================================
    // HEADER TITLES
    // =====================================================

    private fun updateHeader(destination: String) {

        val page = when (destination) {

            DEST_OVERVIEW -> Pair(
                "Good day, Cesar 👋",
                bookingSummary
            )

            DEST_BOOKINGS -> Pair(
                "Appointment management",
                "Accept, reject, complete, or manage customer bookings."
            )

            DEST_CALENDAR -> Pair(
                "Appointment calendar",
                "Review your appointments and shop availability."
            )

            DEST_MORE -> Pair(
                "Management & Settings",
                "Manage your shop and owner account."
            )

            DEST_SERVICES -> Pair(
                "Services & Prices",
                "Manage your services and pricing."
            )

            DEST_HAIRSTYLES -> Pair(
                "Haircut Styles",
                "Manage the haircut options offered to customers."
            )

            DEST_GALLERY -> Pair(
                "Photos & Videos",
                "Manage the work displayed on your customer website."
            )

            DEST_AVAILABILITY -> Pair(
                "Availability",
                "Manage working hours, breaks, and days off."
            )

            else -> Pair(
                "Zayug Cuts",
                "Owner workspace."
            )
        }

        tvPageTitle.text = page.first
        tvPageSubtitle.text = page.second
    }

    // =====================================================
    // UPDATE BOTTOM NAVIGATION
    // =====================================================

    private fun updateBottomNavigation(destination: String) {

        val selectedNavigation = when (destination) {

            DEST_OVERVIEW -> DEST_OVERVIEW
            DEST_BOOKINGS -> DEST_BOOKINGS
            DEST_CALENDAR -> DEST_CALENDAR

            else -> DEST_MORE
        }

        updateNavigationItem(
            navHome,
            iconHome,
            labelHome,
            selectedNavigation == DEST_OVERVIEW
        )

        updateNavigationItem(
            navBookings,
            iconBookings,
            labelBookings,
            selectedNavigation == DEST_BOOKINGS
        )

        updateNavigationItem(
            navCalendar,
            iconCalendar,
            labelCalendar,
            selectedNavigation == DEST_CALENDAR
        )

        updateNavigationItem(
            navMore,
            iconMore,
            labelMore,
            selectedNavigation == DEST_MORE
        )
    }

    // =====================================================
    // NAVIGATION ITEM APPEARANCE
    // =====================================================

    private fun updateNavigationItem(
        container: LinearLayout,
        icon: TextView,
        label: TextView,
        selected: Boolean
    ) {

        val selectedColor = Color.parseColor("#68452F")
        val normalColor = Color.parseColor("#82756A")
        val selectedBackground = Color.parseColor("#F2E5D8")

        container.setBackgroundColor(
            if (selected) selectedBackground
            else Color.TRANSPARENT
        )

        val textColor = if (selected) {
            selectedColor
        } else {
            normalColor
        }

        icon.setTextColor(textColor)
        label.setTextColor(textColor)

        label.setTypeface(
            null,
            if (selected) Typeface.BOLD else Typeface.NORMAL
        )

        container.isSelected = selected

        container.contentDescription =
            if (selected) {
                "${label.text}, selected"
            } else {
                label.text.toString()
            }
    }

    // =====================================================
    // CREATE NOTIFICATION CHANNEL
    // =====================================================

    private fun createNotificationChannel() {

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }

        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            NOTIFICATION_CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {

            description =
                "Alerts for new bookings, cancellations, and appointment updates."

            enableVibration(true)
            setShowBadge(true)
        }

        val manager =
            getSystemService(NotificationManager::class.java)

        manager.createNotificationChannel(channel)

        Log.d(
            NOTIFICATION_TAG,
            "Booking notification channel created."
        )
    }

    // =====================================================
    // REQUEST ANDROID NOTIFICATION PERMISSION
    // =====================================================

    private fun requestNotificationPermissionIfNeeded() {

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return
        }

        val permission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        )

        if (permission != PackageManager.PERMISSION_GRANTED) {

            notificationPermissionLauncher.launch(
                Manifest.permission.POST_NOTIFICATIONS
            )

        } else {

            Log.d(
                NOTIFICATION_TAG,
                "Notification permission already granted."
            )
        }
    }

    // =====================================================
    // CHECK NOTIFICATION AVAILABILITY
    // =====================================================

    private fun canShowNotifications(): Boolean {

        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            Log.w(
                NOTIFICATION_TAG,
                "Notifications are disabled in Android settings."
            )
            return false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {

            val permission = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            )

            if (permission != PackageManager.PERMISSION_GRANTED) {
                Log.w(
                    NOTIFICATION_TAG,
                    "POST_NOTIFICATIONS permission not granted."
                )
                return false
            }
        }

        return true
    }

    // =====================================================
    // BUILD NOTIFICATION CONTENT
    // =====================================================

    private fun getBookingNotificationContent(
        event: ZayugBookingEvent
    ): Pair<String, String> {

        val type = event.eventType
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "_")

        val status = event.status
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "_")

        val title = when {

            type.contains("cancel") ||
                    status.contains("cancel") -> {
                "Booking cancelled"
            }

            type.contains("reject") ||
                    status.contains("reject") -> {
                "Booking rejected"
            }

            type.contains("no_show") ||
                    status.contains("no_show") -> {
                "Customer marked as no-show"
            }

            type.contains("complete") ||
                    status.contains("complete") -> {
                "Appointment completed"
            }

            type.contains("confirm") ||
                    status.contains("confirm") -> {
                "Booking confirmed"
            }

            type.contains("resched") ||
                    status.contains("resched") -> {
                "Booking rescheduled"
            }

            type.contains("new_booking") ||
                    type.contains("created") ||
                    type.contains("submitted") ||
                    type.contains("booked") ||
                    type.contains("booking_received") -> {
                "New booking received"
            }

            else -> {
                "Booking updated"
            }
        }

        val customer = event.customerName.ifBlank {
            "A customer"
        }

        val bookingReference = event.bookingId.ifBlank {
            event.documentId.takeLast(8)
        }

        val details = mutableListOf<String>()

        details.add(customer)
        details.add("Booking #$bookingReference")

        if (event.service.isNotBlank()) {
            details.add(event.service)
        }

        val appointmentDateTime = listOf(
            event.appointmentDate,
            event.appointmentTime
        )
            .filter { it.isNotBlank() }
            .joinToString(" ")

        if (appointmentDateTime.isNotBlank()) {
            details.add(appointmentDateTime)
        }

        val body = details.joinToString(" · ")

        return Pair(title, body)
    }

    // =====================================================
    // CREATE UNIQUE NOTIFICATION KEY
    // =====================================================

    private fun getNotificationKey(
        event: ZayugBookingEvent
    ): String {

        return listOf(
            event.documentId,
            event.eventType.lowercase(Locale.ROOT),
            event.status.lowercase(Locale.ROOT),
            event.createdAt?.seconds?.toString().orEmpty()
        ).joinToString("|")
    }

    // =====================================================
    // PREVENT DUPLICATE NOTIFICATIONS
    // =====================================================

    private fun rememberNotificationKey(key: String): Boolean {

        if (!notifiedEventKeys.add(key)) {
            return false
        }

        while (
            notifiedEventKeys.size >
            MAX_REMEMBERED_NOTIFICATION_KEYS
        ) {

            val iterator = notifiedEventKeys.iterator()

            if (iterator.hasNext()) {
                iterator.next()
                iterator.remove()
            }
        }

        return true
    }

    // =====================================================
    // GENERATE STABLE NOTIFICATION ID
    // =====================================================

    private fun getNotificationId(key: String): Int {

        val id = key.hashCode() and 0x7FFFFFFF

        return if (id == 0) 1 else id
    }

    // =====================================================
    // SHOW BOOKING NOTIFICATION
    // =====================================================

    private fun showBookingNotification(
        event: ZayugBookingEvent
    ) {

        if (!canShowNotifications()) {
            return
        }

        val notificationKey = getNotificationKey(event)

        if (!rememberNotificationKey(notificationKey)) {
            Log.d(
                NOTIFICATION_TAG,
                "Duplicate notification ignored: ${event.documentId}"
            )
            return
        }

        val content = getBookingNotificationContent(event)

        val notificationId =
            getNotificationId(notificationKey)

        // Notification tap opens the Bookings fragment.

        val notificationIntent = Intent(
            this,
            MainActivity::class.java
        ).apply {

            flags =
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP

            putExtra(
                KEY_DESTINATION,
                DEST_BOOKINGS
            )
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            notificationId,
            notificationIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(
            this,
            NOTIFICATION_CHANNEL_ID
        )
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(content.first)
            .setContentText(content.second)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(content.second)
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setColor(Color.parseColor("#68452F"))
            .setContentIntent(pendingIntent)
            .build()

        try {

            NotificationManagerCompat
                .from(this)
                .notify(notificationId, notification)

            Log.i(
                NOTIFICATION_TAG,
                "Notification displayed: ${content.first} - ${event.documentId}"
            )

        } catch (error: SecurityException) {

            Log.e(
                NOTIFICATION_TAG,
                "Unable to display notification.",
                error
            )
        }
    }

    // =====================================================
    // FIREBASE AUTHENTICATION CHECK BEFORE LISTENERS
    // =====================================================

    private fun startFirestoreListeners() {

        if (!isActivityStarted) return
        if (areFirestoreListenersStarted) return
        if (isAuthCheckInProgress) return

        val currentUser = firebaseAuth.currentUser

        if (currentUser == null) {

            Log.e(
                AUTH_TAG,
                "Cannot start Firestore listeners: no authenticated user."
            )

            openLogin()
            return
        }

        val expectedOwnerEmail =
            getString(R.string.firebase_owner_email).trim()

        val actualEmail = currentUser.email.orEmpty().trim()

        if (
            expectedOwnerEmail.isBlank() ||
            !actualEmail.equals(
                expectedOwnerEmail,
                ignoreCase = true
            )
        ) {

            Log.e(
                AUTH_TAG,
                "Firestore listener blocked because the signed-in email is not the configured owner."
            )

            firebaseAuth.signOut()
            openLogin()
            return
        }

        isAuthCheckInProgress = true

        val currentGeneration = ++listenerGeneration

        bookingSummary = "Verifying owner authentication..."
        latestEventSummary = "Connecting to booking activity..."

        updateOverviewHeader()

        Log.d(
            AUTH_TAG,
            "Checking Firebase ID token. Email: $actualEmail, UID: ${currentUser.uid}"
        )

        currentUser.getIdToken(false)
            .addOnSuccessListener { tokenResult ->

                if (
                    !isActivityStarted ||
                    currentGeneration != listenerGeneration ||
                    isFinishing ||
                    isDestroyed
                ) {
                    return@addOnSuccessListener
                }

                isAuthCheckInProgress = false

                if (tokenResult.token.isNullOrBlank()) {

                    Log.e(
                        AUTH_TAG,
                        "Firebase returned an empty ID token."
                    )

                    bookingSummary =
                        "Firebase authentication token is unavailable."

                    updateOverviewHeader()
                    return@addOnSuccessListener
                }

                Log.i(
                    AUTH_TAG,
                    "Firebase ID token retrieved successfully. Email: $actualEmail, UID: ${currentUser.uid}"
                )

                attachFirestoreListeners()
            }
            .addOnFailureListener { error ->

                if (currentGeneration != listenerGeneration) {
                    return@addOnFailureListener
                }

                isAuthCheckInProgress = false
                isFirestoreConnected = false

                Log.e(
                    AUTH_TAG,
                    "Firebase ID token verification failed.",
                    error
                )

                bookingSummary =
                    "Firebase authentication failed. Please sign in again."

                updateOverviewHeader()
            }
    }

    // =====================================================
    // ATTACH FIRESTORE LISTENERS
    // =====================================================

    private fun attachFirestoreListeners() {

        if (!isActivityStarted) return
        if (areFirestoreListenersStarted) return

        areFirestoreListenersStarted = true

        Log.d(
            TAG,
            "Starting Firestore listeners."
        )

        bookingSummary = "Loading bookings from Firestore..."
        latestEventSummary = "Loading recent activity..."

        updateOverviewHeader()

        listenToBookings()
        listenToBookingEvents()
    }

    // =====================================================
    // STOP FIRESTORE LISTENERS
    // =====================================================

    private fun stopFirestoreListeners() {

        listenerGeneration++

        bookingsListener?.remove()
        bookingEventsListener?.remove()

        bookingsListener = null
        bookingEventsListener = null

        areFirestoreListenersStarted = false
        isAuthCheckInProgress = false

        bookingEventsInitialSnapshotReceived = false

        Log.d(
            TAG,
            "Firestore listeners stopped."
        )
    }

    // =====================================================
    // FIRESTORE ERROR HANDLING
    // =====================================================

    private fun getFirestoreErrorMessage(
        error: FirebaseFirestoreException
    ): String {

        return when (error.code) {

            FirebaseFirestoreException.Code.PERMISSION_DENIED -> {
                "Access denied. Check Firestore Security Rules and owner authentication."
            }

            FirebaseFirestoreException.Code.UNAUTHENTICATED -> {
                "Firebase authentication is missing or expired. Please sign in again."
            }

            FirebaseFirestoreException.Code.UNAVAILABLE -> {
                "Firestore is temporarily unavailable. Check your internet connection."
            }

            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> {
                "Firestore request timed out. Please try again."
            }

            else -> {
                "Unable to connect to Firestore: ${error.localizedMessage ?: error.code.name}"
            }
        }
    }

    private fun handleFirestoreError(
        collectionName: String,
        error: FirebaseFirestoreException
    ) {

        isFirestoreConnected = false

        val message = getFirestoreErrorMessage(error)

        Log.e(
            TAG,
            "$collectionName listener failed. Code: ${error.code}. $message",
            error
        )

        Log.e(
            AUTH_TAG,
            "Firestore rejected the request. Current email: ${firebaseAuth.currentUser?.email}, UID: ${firebaseAuth.currentUser?.uid}, Error code: ${error.code}"
        )

        if (collectionName == "bookings") {
            bookingSummary = message
            updateOverviewHeader()
        } else {
            latestEventSummary = message
        }
    }

    // =====================================================
    // LISTEN TO ACTUAL BOOKINGS
    // Collection: bookings
    // =====================================================

    private fun listenToBookings() {

        bookingsListener = firestoreDb
            .collection("bookings")
            .addSnapshotListener(this) {
                    snapshot: QuerySnapshot?,
                    error: FirebaseFirestoreException? ->

                if (error != null) {

                    handleFirestoreError(
                        "bookings",
                        error
                    )

                    return@addSnapshotListener
                }

                if (snapshot == null) return@addSnapshotListener

                latestBookings = snapshot.documents
                    .map { document ->
                        document.toZayugBooking()
                    }
                    .sortedWith(
                        compareBy<ZayugBooking> {
                            it.appointmentDate
                        }.thenBy {
                            it.appointmentTime
                        }
                    )

                isFirestoreConnected = !snapshot.metadata.isFromCache

                updateBookingSummary()

                Log.d(
                    TAG,
                    "Bookings loaded: ${latestBookings.size}, From cache: ${snapshot.metadata.isFromCache}"
                )
            }
    }

    // =====================================================
    // LISTEN TO BOOKING EVENTS
    // Collection: bookingEvents
    // =====================================================

    private fun listenToBookingEvents() {

        // Suppress the first complete server snapshot.
        // It contains historical events, not new notifications.

        bookingEventsInitialSnapshotReceived = false

        bookingEventsListener = firestoreDb
            .collection("bookingEvents")
            .orderBy(
                "createdAt",
                Query.Direction.DESCENDING
            )
            .limit(20)
            .addSnapshotListener(this) {
                    snapshot: QuerySnapshot?,
                    error: FirebaseFirestoreException? ->

                if (error != null) {

                    handleFirestoreError(
                        "bookingEvents",
                        error
                    )

                    return@addSnapshotListener
                }

                if (snapshot == null) return@addSnapshotListener

                latestBookingEvents = snapshot.documents.map {
                    it.toZayugBookingEvent()
                }

                latestEventSummary =
                    latestBookingEvents.firstOrNull()?.let { event ->

                        val eventName = event.eventType
                            .replace("_", " ")
                            .replaceFirstChar {
                                it.uppercase()
                            }

                        "$eventName · ${event.bookingId}"

                    } ?: "No recent booking activity."

                // Wait for a server-backed snapshot before enabling alerts.
                // The cache can be incomplete or outdated.

                if (!bookingEventsInitialSnapshotReceived) {

                    if (!snapshot.metadata.isFromCache) {

                        bookingEventsInitialSnapshotReceived = true

                        Log.d(
                            NOTIFICATION_TAG,
                            "Initial server snapshot received. Existing events will not generate notifications."
                        )
                    }

                    return@addSnapshotListener
                }

                // Do not create alerts from an offline cached snapshot.

                if (snapshot.metadata.isFromCache) {
                    return@addSnapshotListener
                }

                // Process only newly added or modified event documents.

                snapshot.documentChanges.forEach { change ->

                    val isRelevantChange =
                        change.type == DocumentChange.Type.ADDED ||
                                change.type == DocumentChange.Type.MODIFIED

                    if (!isRelevantChange) {
                        return@forEach
                    }

                    // Ignore uncommitted local writes.

                    if (change.document.metadata.hasPendingWrites()) {
                        return@forEach
                    }

                    val event =
                        change.document.toZayugBookingEvent()

                    Log.d(
                        NOTIFICATION_TAG,
                        "New booking event detected: ${event.eventType}, ${event.bookingId}, ${event.status}"
                    )

                    showBookingNotification(event)
                }

                Log.d(
                    TAG,
                    "Booking events loaded: ${latestBookingEvents.size}, From cache: ${snapshot.metadata.isFromCache}"
                )
            }
    }

    // =====================================================
    // UPDATE BOOKING STATISTICS
    // =====================================================

    private fun updateBookingSummary() {

        val today = getManilaDateString()

        val pending = latestBookings.count {
            it.status.contains(
                "pending",
                ignoreCase = true
            )
        }

        val confirmed = latestBookings.count {
            it.status.equals(
                "confirmed",
                ignoreCase = true
            )
        }

        val completed = latestBookings.count {
            it.status.equals(
                "completed",
                ignoreCase = true
            )
        }

        val cancelled = latestBookings.count {
            it.status.equals(
                "cancelled",
                ignoreCase = true
            ) || it.status.equals(
                "canceled",
                ignoreCase = true
            )
        }

        val todayCount = latestBookings.count {
            it.appointmentDate == today
        }

        val connectionText = if (isFirestoreConnected) {
            "Firestore connected"
        } else {
            "Firestore cached data"
        }

        bookingSummary =
            "$connectionText · ${latestBookings.size} bookings · " +
                    "$pending pending · $confirmed confirmed · " +
                    "$todayCount today · $completed completed · " +
                    "$cancelled cancelled"

        updateOverviewHeader()

        Log.d(
            TAG,
            """
            FIRESTORE BOOKING SUMMARY
            Total: ${latestBookings.size}
            Pending: $pending
            Confirmed: $confirmed
            Today: $todayCount
            Completed: $completed
            Cancelled: $cancelled
            """.trimIndent()
        )
    }

    // =====================================================
    // UPDATE OVERVIEW HEADER
    // =====================================================

    private fun updateOverviewHeader() {

        if (
            ::tvPageSubtitle.isInitialized &&
            currentDestination == DEST_OVERVIEW
        ) {
            tvPageSubtitle.text = bookingSummary
        }
    }

    // =====================================================
    // REFRESH FIRESTORE DATA
    // =====================================================

    fun refreshFirestoreData() {

        if (firebaseAuth.currentUser == null) {
            openLogin()
            return
        }

        bookingSummary = "Refreshing Firestore data..."
        updateOverviewHeader()

        stopFirestoreListeners()

        if (isActivityStarted) {
            startFirestoreListeners()
        }
    }

    fun refreshBookings() {
        refreshFirestoreData()
    }

    // =====================================================
    // MANILA DATE
    // =====================================================

    private fun getManilaDateString(): String {

        val formatter = SimpleDateFormat(
            "yyyy-MM-dd",
            Locale.US
        )

        formatter.timeZone =
            TimeZone.getTimeZone("Asia/Manila")

        return formatter.format(Date())
    }

    // =====================================================
    // SIGN OUT
    // =====================================================

    fun logoutOwner() {

        stopFirestoreListeners()

        getSharedPreferences(
            Login.PREFS_NAME,
            MODE_PRIVATE
        ).edit()
            .clear()
            .apply()

        firebaseAuth.signOut()

        Toast.makeText(
            this,
            "You have signed out.",
            Toast.LENGTH_SHORT
        ).show()

        openLogin()
    }

    private fun openLogin() {

        val intent = Intent(
            this,
            Login::class.java
        ).apply {

            flags =
                Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TASK
        }

        startActivity(intent)
        finish()
    }

    // =====================================================
    // BACK NAVIGATION
    // =====================================================

    private fun setupBackNavigation() {

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {

                override fun handleOnBackPressed() {

                    when (currentDestination) {

                        DEST_SERVICES,
                        DEST_HAIRSTYLES,
                        DEST_GALLERY,
                        DEST_AVAILABILITY -> {

                            navigateTo(DEST_MORE)
                        }

                        DEST_BOOKINGS,
                        DEST_CALENDAR,
                        DEST_MORE -> {

                            navigateTo(DEST_OVERVIEW)
                        }

                        else -> {

                            isEnabled = false
                            onBackPressedDispatcher.onBackPressed()
                        }
                    }
                }
            }
        )
    }

    // =====================================================
    // ACTIVITY LIFECYCLE
    // =====================================================

    override fun onStart() {
        super.onStart()

        isActivityStarted = true

        if (
            ::firebaseAuth.isInitialized &&
            ::firestoreDb.isInitialized
        ) {
            registerOwnerFcmToken()
            startFirestoreListeners()
        }
    }

    override fun onStop() {

        isActivityStarted = false

        stopFirestoreListeners()

        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {

        outState.putString(
            KEY_DESTINATION,
            currentDestination
        )

        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {

        stopFirestoreListeners()

        super.onDestroy()
    }
}

// =========================================================
// FIRESTORE DOCUMENT MAPPERS
// =========================================================

private fun DocumentSnapshot.toZayugBooking(): ZayugBooking {

    return ZayugBooking(

        documentId = id,

        bookingId = getString("bookingId").orEmpty(),

        customerName = getString("customerName").orEmpty(),

        phoneNumber = getString("phoneNumber").orEmpty(),

        email = getString("email").orEmpty(),

        service = getString("service").orEmpty(),

        pricePHP = (get("pricePHP") as? Number)?.toDouble() ?: 0.0,

        appointmentDate = getString("appointmentDate").orEmpty(),

        appointmentTime = getString("appointmentTime").orEmpty(),

        notes = getString("notes").orEmpty(),

        status = getString("status")
            ?: "Pending confirmation",

        haircutStyle = getString("haircutStyle").orEmpty(),

        rowNumber = (get("rowNumber") as? Number)?.toInt() ?: 0,

        submittedAt = getTimestamp("submittedAt")
    )
}

private fun DocumentSnapshot.toZayugBookingEvent(): ZayugBookingEvent {

    return ZayugBookingEvent(

        documentId = id,

        eventId = getString("eventId") ?: id,

        eventType = getString("eventType").orEmpty(),

        bookingId = getString("bookingId").orEmpty(),

        customerName = getString("customerName").orEmpty(),

        service = getString("service").orEmpty(),

        pricePHP = (get("pricePHP") as? Number)?.toDouble() ?: 0.0,

        appointmentDate = getString("appointmentDate").orEmpty(),

        appointmentTime = getString("appointmentTime").orEmpty(),

        status = getString("status").orEmpty(),

        haircutStyle = getString("haircutStyle").orEmpty(),

        source = getString("source").orEmpty(),

        createdAt = getTimestamp("createdAt")
    )
}
