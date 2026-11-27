
package com.example.zayugcuts.Fragment

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

import androidx.fragment.app.Fragment

import com.example.zayugcuts.MainActivity
import com.example.zayugcuts.R
import com.example.zayugcuts.ZayugBooking

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.QuerySnapshot

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class OverviewFragment : Fragment(R.layout.fragment_overview) {

    companion object {
        private const val TAG = "ZayugOverview"
        private const val MAX_UPCOMING_APPOINTMENTS = 5
    }

    // =====================================================
    // FIRESTORE
    // =====================================================

    private var bookingsListener: ListenerRegistration? = null

    // =====================================================
    // DASHBOARD VIEWS
    // =====================================================

    private var tvDashboardDate: TextView? = null

    private var tvPendingCount: TextView? = null
    private var tvConfirmedCount: TextView? = null
    private var tvTodayCount: TextView? = null
    private var tvCompletedCount: TextView? = null

    private var llUpcomingAppointments: LinearLayout? = null
    private var tvUpcomingEmpty: TextView? = null

    // =====================================================
    // ACTIVITY
    // =====================================================

    private val mainActivity: MainActivity?
        get() = activity as? MainActivity

    // =====================================================
    // FRAGMENT VIEW CREATED
    // =====================================================

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        initializeViews(view)

        displayDashboardDate()

        setupQuickActions(view)

        setupBookingsNavigation(view)

        showLoadingState()

        startBookingsListener()
    }

    // =====================================================
    // INITIALIZE XML VIEWS
    // =====================================================

    private fun initializeViews(view: View) {

        tvDashboardDate =
            view.findViewById(R.id.tvDashboardDate)

        tvPendingCount =
            view.findViewById(R.id.tvPendingCount)

        tvConfirmedCount =
            view.findViewById(R.id.tvConfirmedCount)

        tvTodayCount =
            view.findViewById(R.id.tvTodayCount)

        tvCompletedCount =
            view.findViewById(R.id.tvCompletedCount)

        llUpcomingAppointments =
            view.findViewById(R.id.llUpcomingAppointments)

        tvUpcomingEmpty =
            view.findViewById(R.id.tvUpcomingEmpty)
    }

    // =====================================================
    // DISPLAY TODAY'S DATE
    // =====================================================

    private fun displayDashboardDate() {

        val formatter = SimpleDateFormat(
            "EEEE, MMMM d, yyyy",
            Locale.US
        )

        formatter.timeZone =
            TimeZone.getTimeZone("Asia/Manila")

        tvDashboardDate?.text = formatter.format(Date())
    }

    // =====================================================
    // QUICK ACTIONS
    // =====================================================

    private fun setupQuickActions(view: View) {

        view.findViewById<View>(R.id.actionCalendar)
            .setOnClickListener {
                navigate(MainActivity.DEST_CALENDAR)
            }

        view.findViewById<View>(R.id.actionServices)
            .setOnClickListener {
                navigate(MainActivity.DEST_SERVICES)
            }

        view.findViewById<View>(R.id.actionGallery)
            .setOnClickListener {
                navigate(MainActivity.DEST_GALLERY)
            }

        view.findViewById<View>(R.id.actionAvailability)
            .setOnClickListener {
                navigate(MainActivity.DEST_AVAILABILITY)
            }
    }

    // =====================================================
    // VIEW ALL BOOKINGS
    // =====================================================

    private fun setupBookingsNavigation(view: View) {

        view.findViewById<View>(R.id.btnViewAllBookings)
            .setOnClickListener {
                navigate(MainActivity.DEST_BOOKINGS)
            }
    }

    // =====================================================
    // NAVIGATE TO ANOTHER FRAGMENT
    // =====================================================

    private fun navigate(destination: String) {
        mainActivity?.navigateTo(destination)
    }

    // =====================================================
    // FIRESTORE LISTENER
    // Collection: bookings
    // =====================================================

    private fun startBookingsListener() {

        val host = mainActivity

        if (host == null) {

            showEmptyState(
                "Unable to open the dashboard."
            )

            Log.e(TAG, "MainActivity is unavailable.")
            return
        }

        if (host.getCurrentOwnerUid().isNullOrBlank()) {

            showEmptyState(
                "Please sign in to view your appointments."
            )

            Log.e(TAG, "No authenticated Firebase owner.")
            return
        }

        bookingsListener?.remove()
        bookingsListener = null

        Log.d(
            TAG,
            "Starting real-time bookings listener."
        )

        bookingsListener = host
            .getFirestoreInstance()
            .collection("bookings")
            .addSnapshotListener {
                    snapshot: QuerySnapshot?,
                    error: FirebaseFirestoreException? ->

                if (!isAdded || view == null) {
                    return@addSnapshotListener
                }

                if (error != null) {

                    Log.e(
                        TAG,
                        "Unable to retrieve bookings from Firestore. Code: ${error.code}",
                        error
                    )

                    val errorMessage = when (error.code) {

                        FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                            "Access denied. Check your Firestore Security Rules."

                        FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                            "Your Firebase session has expired. Please sign in again."

                        FirebaseFirestoreException.Code.UNAVAILABLE ->
                            "Unable to connect. Check your internet connection."

                        else ->
                            "Unable to load appointments. Please try again."
                    }

                    showEmptyState(errorMessage)

                    return@addSnapshotListener
                }

                if (snapshot == null) {
                    showEmptyState("No booking data available.")
                    return@addSnapshotListener
                }

                val bookings = snapshot.documents.map { document ->

                    ZayugBooking(

                        documentId = document.id,

                        bookingId =
                            document.getString("bookingId").orEmpty(),

                        customerName =
                            document.getString("customerName").orEmpty(),

                        phoneNumber =
                            document.getString("phoneNumber").orEmpty(),

                        email =
                            document.getString("email").orEmpty(),

                        service =
                            document.getString("service").orEmpty(),

                        pricePHP =
                            (document.get("pricePHP") as? Number)
                                ?.toDouble() ?: 0.0,

                        appointmentDate =
                            document.getString("appointmentDate").orEmpty(),

                        appointmentTime =
                            document.getString("appointmentTime").orEmpty(),

                        notes =
                            document.getString("notes").orEmpty(),

                        status =
                            document.getString("status")
                                ?: "Pending confirmation",

                        haircutStyle =
                            document.getString("haircutStyle").orEmpty(),

                        rowNumber =
                            (document.get("rowNumber") as? Number)
                                ?.toInt() ?: 0,

                        submittedAt =
                            document.getTimestamp("submittedAt")
                    )
                }

                Log.d(
                    TAG,
                    "Successfully received ${bookings.size} bookings. From cache: ${snapshot.metadata.isFromCache}"
                )

                updateDashboard(bookings)
            }
    }

    // =====================================================
    // UPDATE DASHBOARD STATISTICS
    // =====================================================

    private fun updateDashboard(bookings: List<ZayugBooking>) {

        if (!isAdded) return

        val today = getManilaDateString()

        val pending = bookings.count {
            it.status.contains(
                "pending",
                ignoreCase = true
            )
        }

        val confirmed = bookings.count {
            it.status.equals(
                "confirmed",
                ignoreCase = true
            )
        }

        val completed = bookings.count {
            it.status.equals(
                "completed",
                ignoreCase = true
            )
        }

        val todayAppointments = bookings.count {

            it.appointmentDate == today &&
                    !isCancelledOrRejected(it.status)
        }

        tvPendingCount?.text = pending.toString()
        tvConfirmedCount?.text = confirmed.toString()
        tvTodayCount?.text = todayAppointments.toString()
        tvCompletedCount?.text = completed.toString()

        displayUpcomingAppointments(bookings, today)

        Log.d(
            TAG,
            """
            DASHBOARD UPDATED
            Total bookings: ${bookings.size}
            Pending: $pending
            Confirmed: $confirmed
            Today: $todayAppointments
            Completed: $completed
            """.trimIndent()
        )
    }

    // =====================================================
    // UPCOMING APPOINTMENTS
    // =====================================================

    private fun displayUpcomingAppointments(
        bookings: List<ZayugBooking>,
        today: String
    ) {

        val container = llUpcomingAppointments ?: return
        val emptyView = tvUpcomingEmpty ?: return

        container.removeAllViews()

        val upcomingBookings = bookings
            .filter { booking ->

                booking.appointmentDate >= today &&
                        isUpcomingStatus(booking.status)
            }
            .sortedWith(
                compareBy<ZayugBooking> {
                    it.appointmentDate
                }.thenBy {
                    it.appointmentTime
                }
            )
            .take(MAX_UPCOMING_APPOINTMENTS)

        if (upcomingBookings.isEmpty()) {

            emptyView.text = "No upcoming appointments"
            emptyView.visibility = View.VISIBLE

            container.addView(emptyView)

            return
        }

        emptyView.visibility = View.GONE

        upcomingBookings.forEachIndexed { index, booking ->

            val appointmentCard = createAppointmentCard(booking)

            container.addView(appointmentCard)

            if (index != upcomingBookings.lastIndex) {

                val divider = View(requireContext()).apply {
                    setBackgroundColor(
                        Color.parseColor("#EFE7DF")
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(1)
                    ).apply {
                        topMargin = dp(10)
                        bottomMargin = dp(10)
                    }
                }

                container.addView(divider)
            }
        }
    }

    // =====================================================
    // CREATE APPOINTMENT CARD
    // =====================================================

    private fun createAppointmentCard(
        booking: ZayugBooking
    ): LinearLayout {

        val context = requireContext()

        val card = LinearLayout(context).apply {

            orientation = LinearLayout.VERTICAL

            background = roundedBackground(
                "#FFFDF9",
                14f,
                "#EFE7DF"
            )

            setPadding(
                dp(13),
                dp(12),
                dp(13),
                dp(12)
            )

            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        // ---------------------------------------------
        // CUSTOMER NAME AND STATUS
        // ---------------------------------------------

        val header = LinearLayout(context).apply {

            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val customerName = createTextView(
            text = booking.customerName.ifBlank {
                "Customer"
            },
            size = 14f,
            color = "#2C211A",
            bold = true
        ).apply {

            maxLines = 1

            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        }

        val statusView = createTextView(
            text = booking.status,
            size = 10f,
            color = getStatusTextColor(booking.status),
            bold = true
        ).apply {

            background = roundedBackground(
                getStatusBackgroundColor(booking.status),
                20f
            )

            setPadding(
                dp(9),
                dp(5),
                dp(9),
                dp(5)
            )

            maxLines = 1
        }

        header.addView(customerName)
        header.addView(statusView)

        card.addView(header)

        // ---------------------------------------------
        // SERVICE
        // ---------------------------------------------

        val serviceText = listOf(
            booking.service,
            booking.haircutStyle
        )
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" · ")
            .ifBlank { "Barber service" }

        card.addView(
            createTextView(
                text = serviceText,
                size = 12f,
                color = "#82756A"
            ).apply {

                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(5)
                }
            }
        )

        // ---------------------------------------------
        // DATE AND TIME
        // ---------------------------------------------

        val appointmentDate = formatAppointmentDate(
            booking.appointmentDate
        )

        val appointmentTime = formatAppointmentTime(
            booking.appointmentTime
        )

        val dateTime = if (appointmentTime.isBlank()) {
            appointmentDate
        } else {
            "$appointmentDate  ·  $appointmentTime"
        }

        card.addView(
            createTextView(
                text = dateTime,
                size = 12f,
                color = "#68452F",
                bold = true
            ).apply {

                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(9)
                }
            }
        )

        // ---------------------------------------------
        // BOOKING REFERENCE AND PRICE
        // ---------------------------------------------

        val footer = LinearLayout(context).apply {

            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL

            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
            }
        }

        val reference = createTextView(
            text = booking.bookingId.ifBlank {
                "Booking reference unavailable"
            },
            size = 10f,
            color = "#A3978B"
        ).apply {

            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        }

        val price = createTextView(
            text = if (booking.pricePHP > 0) {
                String.format(
                    Locale.US,
                    "₱%.2f",
                    booking.pricePHP
                )
            } else {
                ""
            },
            size = 12f,
            color = "#68452F",
            bold = true
        )

        footer.addView(reference)
        footer.addView(price)

        card.addView(footer)

        return card
    }

    // =====================================================
    // TEXT VIEW HELPER
    // =====================================================

    private fun createTextView(
        text: String,
        size: Float,
        color: String,
        bold: Boolean = false
    ): TextView {

        return TextView(requireContext()).apply {

            this.text = text

            setTextSize(
                TypedValue.COMPLEX_UNIT_SP,
                size
            )

            setTextColor(
                Color.parseColor(color)
            )

            if (bold) {
                setTypeface(null, Typeface.BOLD)
            }

            gravity = Gravity.CENTER_VERTICAL
        }
    }

    // =====================================================
    // STATUS COLORS
    // =====================================================

    private fun getStatusTextColor(status: String): String {

        return when {

            status.equals("confirmed", true) ->
                "#2F7757"

            status.contains("pending", true) ->
                "#8B5A13"

            status.equals("completed", true) ->
                "#2F7757"

            status.equals("cancelled", true) ||
                    status.equals("canceled", true) ||
                    status.equals("rejected", true) ||
                    status.equals("no-show", true) ->
                "#A63D36"

            else ->
                "#68452F"
        }
    }

    private fun getStatusBackgroundColor(status: String): String {

        return when {

            status.equals("confirmed", true) ||
                    status.equals("completed", true) ->
                "#E3F1E8"

            status.contains("pending", true) ->
                "#FFF0D5"

            status.equals("cancelled", true) ||
                    status.equals("canceled", true) ||
                    status.equals("rejected", true) ||
                    status.equals("no-show", true) ->
                "#FCE9E7"

            else ->
                "#EFE5DA"
        }
    }

    // =====================================================
    // BOOKING STATUS FILTERS
    // =====================================================

    private fun isUpcomingStatus(status: String): Boolean {

        return status.contains(
            "pending",
            ignoreCase = true
        ) || status.equals(
            "confirmed",
            ignoreCase = true
        )
    }

    private fun isCancelledOrRejected(status: String): Boolean {

        return status.equals("cancelled", true) ||
                status.equals("canceled", true) ||
                status.equals("rejected", true)
    }

    // =====================================================
    // LOADING STATE
    // =====================================================

    private fun showLoadingState() {

        tvPendingCount?.text = "—"
        tvConfirmedCount?.text = "—"
        tvTodayCount?.text = "—"
        tvCompletedCount?.text = "—"

        showEmptyState("Loading appointments...")
    }

    // =====================================================
    // EMPTY OR ERROR STATE
    // =====================================================

    private fun showEmptyState(message: String) {

        val container = llUpcomingAppointments ?: return
        val emptyView = tvUpcomingEmpty ?: return

        container.removeAllViews()

        emptyView.text = message
        emptyView.visibility = View.VISIBLE

        container.addView(emptyView)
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
    // APPOINTMENT DATE FORMATTING
    // =====================================================

    private fun formatAppointmentDate(date: String): String {

        if (date.isBlank()) return "Date unavailable"

        return try {

            val input = SimpleDateFormat(
                "yyyy-MM-dd",
                Locale.US
            )

            input.isLenient = false

            val parsedDate = input.parse(date)
                ?: return date

            SimpleDateFormat(
                "EEE, MMM d",
                Locale.US
            ).format(parsedDate)

        } catch (exception: Exception) {

            Log.w(
                TAG,
                "Unable to format appointment date: $date",
                exception
            )

            date
        }
    }

    // =====================================================
    // APPOINTMENT TIME FORMATTING
    // =====================================================

    private fun formatAppointmentTime(time: String): String {

        if (time.isBlank()) return ""

        return try {

            val input = SimpleDateFormat(
                "HH:mm",
                Locale.US
            )

            input.isLenient = false

            val parsedTime = input.parse(time)
                ?: return time

            SimpleDateFormat(
                "h:mm a",
                Locale.US
            ).format(parsedTime)

        } catch (exception: Exception) {

            // If the stored value is already formatted, display it.
            time
        }
    }

    // =====================================================
    // ROUNDED BACKGROUND
    // =====================================================

    private fun roundedBackground(
        color: String,
        radius: Float,
        strokeColor: String? = null
    ): GradientDrawable {

        return GradientDrawable().apply {

            setColor(Color.parseColor(color))

            cornerRadius = dp(radius).toFloat()

            if (strokeColor != null) {
                setStroke(
                    dp(1),
                    Color.parseColor(strokeColor)
                )
            }
        }
    }

    // =====================================================
    // DP CONVERSION
    // =====================================================

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun dp(value: Float): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    // =====================================================
    // FRAGMENT CLEANUP
    // =====================================================

    override fun onDestroyView() {

        bookingsListener?.remove()
        bookingsListener = null

        tvDashboardDate = null

        tvPendingCount = null
        tvConfirmedCount = null
        tvTodayCount = null
        tvCompletedCount = null

        llUpcomingAppointments = null
        tvUpcomingEmpty = null

        super.onDestroyView()
    }
}
