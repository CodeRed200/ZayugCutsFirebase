
package com.example.zayugcuts.Fragment

import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.util.Log
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

import com.example.zayugcuts.MainActivity
import com.example.zayugcuts.R
import com.example.zayugcuts.ZayugBooking

import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.QuerySnapshot

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class CalendarFragment : Fragment(R.layout.fragment_calendar) {

    companion object {
        private const val TAG = "ZayugCalendar"
        private const val COLLECTION_BOOKINGS = "bookings"
        private const val CALENDAR_DAYS_COUNT = 42

        private val MANILA_TIME_ZONE =
            TimeZone.getTimeZone("Asia/Manila")
    }

    // =====================================================
    // FIRESTORE
    // =====================================================

    private var bookingsListener: ListenerRegistration? = null

    private var bookings: List<ZayugBooking> = emptyList()

    private var bookingsByDate: Map<String, List<ZayugBooking>> =
        emptyMap()

    private var hasLoadedBookings = false

    // =====================================================
    // CALENDAR STATE
    // =====================================================

    private var selectedDate: Calendar = createManilaCalendar()

    private var monthCursor: Calendar = createManilaCalendar()

    // =====================================================
    // XML VIEWS
    // =====================================================

    private var tvCalendarMonth: TextView? = null
    private var tvSelectedCalendarDate: TextView? = null
    private var tvSelectedDayBookingCount: TextView? = null

    private var tvSelectedDayAvailability: TextView? = null
    private var tvSelectedDayAvailabilityDetails: TextView? = null

    private var rvCalendarDays: RecyclerView? = null
    private var rvDayBookings: RecyclerView? = null

    private var layoutDayBookingsEmpty: LinearLayout? = null

    private var btnPreviousMonth: ImageButton? = null
    private var btnNextMonth: ImageButton? = null
    private var btnCalendarToday: TextView? = null

    // =====================================================
    // ADAPTERS
    // =====================================================

    private var calendarAdapter: CalendarDaysAdapter? = null
    private var bookingsAdapter: DayBookingsAdapter? = null

    // =====================================================
    // FRAGMENT INITIALIZATION
    // =====================================================

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        initializeCalendarState()
        initializeViews(view)
        initializeRecyclerViews()
        setupMonthNavigation()
        setupTodayButton()

        renderCalendar()
        updateSelectedDatePanel()

        showLoadingState()

        startBookingsListener()
    }

    // =====================================================
    // INITIALIZE CALENDAR STATE
    // =====================================================

    private fun initializeCalendarState() {

        selectedDate = createManilaCalendar()

        monthCursor = createManilaCalendar().apply {
            set(Calendar.DAY_OF_MONTH, 1)
        }
    }

    // =====================================================
    // INITIALIZE XML VIEWS
    // =====================================================

    private fun initializeViews(view: View) {

        tvCalendarMonth =
            view.findViewById(R.id.tvCalendarMonth)

        tvSelectedCalendarDate =
            view.findViewById(R.id.tvSelectedCalendarDate)

        tvSelectedDayBookingCount =
            view.findViewById(R.id.tvSelectedDayBookingCount)

        tvSelectedDayAvailability =
            view.findViewById(R.id.tvSelectedDayAvailability)

        tvSelectedDayAvailabilityDetails =
            view.findViewById(R.id.tvSelectedDayAvailabilityDetails)

        rvCalendarDays =
            view.findViewById(R.id.rvCalendarDays)

        rvDayBookings =
            view.findViewById(R.id.rvDayBookings)

        layoutDayBookingsEmpty =
            view.findViewById(R.id.layoutDayBookingsEmpty)

        btnPreviousMonth =
            view.findViewById(R.id.btnPreviousMonth)

        btnNextMonth =
            view.findViewById(R.id.btnNextMonth)

        btnCalendarToday =
            view.findViewById(R.id.btnCalendarToday)
    }

    // =====================================================
    // INITIALIZE RECYCLER VIEWS
    // =====================================================

    private fun initializeRecyclerViews() {

        val calendarView = rvCalendarDays ?: return
        val bookingView = rvDayBookings ?: return

        calendarAdapter = CalendarDaysAdapter { date ->
            selectDate(date)
        }

        calendarView.apply {
            layoutManager = GridLayoutManager(
                requireContext(),
                7
            )
            adapter = calendarAdapter
            isNestedScrollingEnabled = false
            setHasFixedSize(true)
        }

        bookingsAdapter = DayBookingsAdapter { booking ->

            showBookingDetails(booking)
        }

        bookingView.apply {
            layoutManager = LinearLayoutManager(
                requireContext()
            )
            adapter = bookingsAdapter
            isNestedScrollingEnabled = false
            setHasFixedSize(false)
        }
    }

    // =====================================================
    // MONTH NAVIGATION
    // =====================================================

    private fun setupMonthNavigation() {

        btnPreviousMonth?.setOnClickListener {
            changeMonth(-1)
        }

        btnNextMonth?.setOnClickListener {
            changeMonth(1)
        }
    }

    private fun changeMonth(amount: Int) {

        val previousDay = selectedDate.get(
            Calendar.DAY_OF_MONTH
        )

        monthCursor.add(
            Calendar.MONTH,
            amount
        )

        val maximumDay = monthCursor.getActualMaximum(
            Calendar.DAY_OF_MONTH
        )

        selectedDate = (monthCursor.clone() as Calendar).apply {

            set(
                Calendar.DAY_OF_MONTH,
                minOf(previousDay, maximumDay)
            )
        }

        renderCalendar()
        updateSelectedDatePanel()
    }

    // =====================================================
    // GO TO TODAY
    // =====================================================

    private fun setupTodayButton() {

        btnCalendarToday?.setOnClickListener {
            goToToday()
        }
    }

    private fun goToToday() {

        selectedDate = createManilaCalendar()

        monthCursor = createManilaCalendar().apply {
            set(Calendar.DAY_OF_MONTH, 1)
        }

        renderCalendar()
        updateSelectedDatePanel()
    }

    // =====================================================
    // SELECT DATE
    // =====================================================

    private fun selectDate(date: Calendar) {

        selectedDate = date.clone() as Calendar

        monthCursor = (date.clone() as Calendar).apply {
            set(Calendar.DAY_OF_MONTH, 1)
        }

        renderCalendar()
        updateSelectedDatePanel()
    }

    // =====================================================
    // RENDER MONTH
    // =====================================================

    private fun renderCalendar() {

        val monthView = tvCalendarMonth ?: return
        val adapter = calendarAdapter ?: return

        monthView.text = formatMonth(monthCursor.time)

        val firstDay = (monthCursor.clone() as Calendar).apply {
            set(Calendar.DAY_OF_MONTH, 1)
        }

        // Calendar.SUNDAY = 1.
        // The first calendar cell must begin on Sunday.
        val offset = firstDay.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY

        val calendarStart = (firstDay.clone() as Calendar).apply {
            add(Calendar.DAY_OF_MONTH, -offset)
        }

        val selectedKey = formatDateKey(selectedDate.time)
        val todayKey = getTodayDateKey()

        val days = mutableListOf<CalendarDayItem>()

        for (index in 0 until CALENDAR_DAYS_COUNT) {

            val dayCalendar = calendarStart.clone() as Calendar

            dayCalendar.add(
                Calendar.DAY_OF_MONTH,
                index
            )

            val dateKey = formatDateKey(dayCalendar.time)

            val activeAppointmentCount = bookingsByDate[dateKey]
                .orEmpty()
                .count { isActiveAppointment(it.status) }

            val isCurrentMonth =
                dayCalendar.get(Calendar.MONTH) ==
                        monthCursor.get(Calendar.MONTH) &&
                        dayCalendar.get(Calendar.YEAR) ==
                        monthCursor.get(Calendar.YEAR)

            days.add(
                CalendarDayItem(
                    date = dayCalendar,
                    dateKey = dateKey,
                    dayNumber = dayCalendar.get(
                        Calendar.DAY_OF_MONTH
                    ),
                    isCurrentMonth = isCurrentMonth,
                    isToday = dateKey == todayKey,
                    isSelected = dateKey == selectedKey,
                    appointmentCount = activeAppointmentCount
                )
            )
        }

        adapter.submitItems(days)
    }

    // =====================================================
    // UPDATE SELECTED DATE PANEL
    // =====================================================

    private fun updateSelectedDatePanel() {

        val dateKey = formatDateKey(selectedDate.time)

        val dateBookings = bookingsByDate[dateKey].orEmpty()

        tvSelectedCalendarDate?.text =
            formatSelectedDate(selectedDate.time)

        tvSelectedDayBookingCount?.text =
            formatBookingCount(dateBookings.size)

        updateAvailabilityInformation(dateBookings)

        bookingsAdapter?.submitItems(dateBookings)

        updateEmptyBookingsState(dateBookings)
    }

    // =====================================================
    // AVAILABILITY INFORMATION
    // =====================================================

    private fun updateAvailabilityInformation(
        dateBookings: List<ZayugBooking>
    ) {

        if (dateBookings.isEmpty()) {

            tvSelectedDayAvailability?.text =
                "No appointments recorded"

            tvSelectedDayAvailabilityDetails?.text =
                "No customer bookings are recorded for this date. Check your Availability settings for working hours and blocked dates."

        } else {

            val activeCount = dateBookings.count {
                isActiveAppointment(it.status)
            }

            tvSelectedDayAvailability?.text =
                "$activeCount active appointment${if (activeCount == 1) "" else "s"} scheduled"

            tvSelectedDayAvailabilityDetails?.text =
                "Review the customer bookings below. Working hours, breaks, and blocked dates are managed in Availability."
        }
    }

    // =====================================================
    // FIRESTORE BOOKINGS LISTENER
    // =====================================================

    private fun startBookingsListener() {

        val host = activity as? MainActivity

        if (host == null) {

            showErrorState(
                "Unable to access the owner workspace.",
                "Please reopen the calendar."
            )

            return
        }

        if (host.getCurrentOwnerUid().isNullOrBlank()) {

            showErrorState(
                "Authentication required.",
                "Please sign in to view appointment information."
            )

            return
        }

        bookingsListener?.remove()
        bookingsListener = null

        Log.d(
            TAG,
            "Starting Firestore bookings listener."
        )

        bookingsListener = host
            .getFirestoreInstance()
            .collection(COLLECTION_BOOKINGS)
            .addSnapshotListener {
                    snapshot: QuerySnapshot?,
                    error: FirebaseFirestoreException? ->

                if (!isAdded || rvCalendarDays == null) {
                    return@addSnapshotListener
                }

                if (error != null) {

                    Log.e(
                        TAG,
                        "Bookings listener failed: ${error.code}",
                        error
                    )

                    handleFirestoreError(error)

                    return@addSnapshotListener
                }

                if (snapshot == null) {
                    return@addSnapshotListener
                }

                bookings = snapshot.documents.map { document ->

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

                bookingsByDate = bookings
                    .filter {
                        it.appointmentDate.isNotBlank()
                    }
                    .groupBy {
                        it.appointmentDate
                    }

                hasLoadedBookings = true

                Log.d(
                    TAG,
                    "Loaded ${bookings.size} bookings. From cache: ${snapshot.metadata.isFromCache}"
                )

                renderCalendar()
                updateSelectedDatePanel()
            }
    }

    // =====================================================
    // FIRESTORE ERROR HANDLING
    // =====================================================

    private fun handleFirestoreError(
        error: FirebaseFirestoreException
    ) {

        hasLoadedBookings = false

        val title: String
        val message: String

        when (error.code) {

            FirebaseFirestoreException.Code.PERMISSION_DENIED -> {

                title = "Access denied"

                message =
                    "Firestore rejected access to the bookings collection. Check your Firebase owner account and Security Rules."
            }

            FirebaseFirestoreException.Code.UNAUTHENTICATED -> {

                title = "Authentication required"

                message =
                    "Your Firebase session is unavailable. Please sign in again."
            }

            FirebaseFirestoreException.Code.UNAVAILABLE -> {

                title = "Connection unavailable"

                message =
                    "Check your internet connection and try refreshing the calendar."
            }

            else -> {

                title = "Unable to load appointments"

                message =
                    error.localizedMessage
                        ?: "An unexpected Firestore error occurred."
            }
        }

        bookings = emptyList()
        bookingsByDate = emptyMap()

        Log.e(
            TAG,
            "$title: $message",
            error
        )

        renderCalendar()

        bookingsAdapter?.submitItems(emptyList())

        showErrorState(
            title,
            message
        )

        updateAvailabilityInformation(emptyList())

        tvSelectedDayBookingCount?.text = "Unavailable"
    }

    // =====================================================
    // LOADING STATE
    // =====================================================

    private fun showLoadingState() {

        updateEmptyStateTexts(
            "Loading appointments...",
            "Connecting to your Firestore booking records."
        )

        layoutDayBookingsEmpty?.visibility = View.VISIBLE
        rvDayBookings?.visibility = View.GONE
    }

    // =====================================================
    // EMPTY BOOKINGS STATE
    // =====================================================

    private fun updateEmptyBookingsState(
        dateBookings: List<ZayugBooking>
    ) {

        if (!hasLoadedBookings) return

        if (dateBookings.isEmpty()) {

            showEmptyState(
                "No appointments for this date",
                "Customer bookings will appear here."
            )

        } else {

            layoutDayBookingsEmpty?.visibility = View.GONE
            rvDayBookings?.visibility = View.VISIBLE
        }
    }

    private fun showEmptyState(
        title: String,
        subtitle: String
    ) {

        updateEmptyStateTexts(
            title,
            subtitle
        )

        layoutDayBookingsEmpty?.visibility = View.VISIBLE
        rvDayBookings?.visibility = View.GONE
    }

    private fun showErrorState(
        title: String,
        message: String
    ) {

        showEmptyState(
            title,
            message
        )

        tvSelectedDayAvailability?.text =
            "Booking data unavailable"

        tvSelectedDayAvailabilityDetails?.text =
            "The calendar could not retrieve the appointment records."
    }

    private fun updateEmptyStateTexts(
        title: String,
        subtitle: String
    ) {

        val emptyLayout = layoutDayBookingsEmpty ?: return

        // The XML empty state has three direct children:
        // icon, title, and subtitle.
        (emptyLayout.getChildAt(1) as? TextView)?.text = title
        (emptyLayout.getChildAt(2) as? TextView)?.text = subtitle
    }

    // =====================================================
    // SHOW BOOKING DETAILS
    // =====================================================

    private fun showBookingDetails(
        booking: ZayugBooking
    ) {

        if (!isAdded) return

        val serviceName = listOf(
            booking.service,
            booking.haircutStyle
        )
            .filter {
                it.isNotBlank()
            }
            .distinct()
            .joinToString(" · ")
            .ifBlank {
                "Not specified"
            }

        val date = formatAppointmentDate(
            booking.appointmentDate
        )

        val time = formatAppointmentTime(
            booking.appointmentTime
        )

        val price = if (booking.pricePHP > 0) {
            String.format(
                Locale.US,
                "₱%.2f",
                booking.pricePHP
            )
        } else {
            "Not specified"
        }

        val details = """
            Booking reference: ${booking.bookingId.ifBlank { "Not available" }}

            Customer: ${booking.customerName.ifBlank { "Not provided" }}

            Service: $serviceName

            Date: $date

            Time: $time

            Price: $price

            Phone: ${booking.phoneNumber.ifBlank { "Not provided" }}

            Email: ${booking.email.ifBlank { "Not provided" }}

            Status: ${booking.status}

            Notes: ${booking.notes.ifBlank { "No additional notes." }}
        """.trimIndent()

        AlertDialog.Builder(requireContext())
            .setTitle("Appointment details")
            .setMessage(details)
            .setPositiveButton("Close", null)
            .show()
    }

    // =====================================================
    // CALENDAR DAY MODEL
    // =====================================================

    private data class CalendarDayItem(
        val date: Calendar,
        val dateKey: String,
        val dayNumber: Int,
        val isCurrentMonth: Boolean,
        val isToday: Boolean,
        val isSelected: Boolean,
        val appointmentCount: Int
    )

    // =====================================================
    // CALENDAR DAYS ADAPTER
    // =====================================================

    private inner class CalendarDaysAdapter(
        private val onDateSelected: (Calendar) -> Unit
    ) : RecyclerView.Adapter<CalendarDayViewHolder>() {

        private var items: List<CalendarDayItem> = emptyList()

        fun submitItems(newItems: List<CalendarDayItem>) {

            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int
        ): CalendarDayViewHolder {

            val context = parent.context

            val root = LinearLayout(context).apply {

                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER

                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(47)
                ).apply {
                    bottomMargin = dp(1)
                }

                background = roundedBackground(
                    "#FFFDF9",
                    9f
                )
            }

            val dayText = TextView(context).apply {

                gravity = Gravity.CENTER

                setTextSize(
                    TypedValue.COMPLEX_UNIT_SP,
                    13f
                )

                setTypeface(
                    null,
                    Typeface.BOLD
                )

                includeFontPadding = false
            }

            val appointmentDot = View(context).apply {

                layoutParams = LinearLayout.LayoutParams(
                    dp(5),
                    dp(5)
                ).apply {
                    topMargin = dp(3)
                }

                background = roundedBackground(
                    "#C59A70",
                    20f
                )

                visibility = View.INVISIBLE
            }

            root.addView(dayText)
            root.addView(appointmentDot)

            return CalendarDayViewHolder(
                root,
                dayText,
                appointmentDot
            )
        }

        override fun onBindViewHolder(
            holder: CalendarDayViewHolder,
            position: Int
        ) {

            val item = items[position]

            holder.dayText.text =
                item.dayNumber.toString()

            holder.dayText.setTextColor(

                when {

                    item.isSelected ->
                        Color.WHITE

                    !item.isCurrentMonth ->
                        Color.parseColor("#B8ADA2")

                    item.isToday ->
                        Color.parseColor("#68452F")

                    else ->
                        Color.parseColor("#2C211A")
                }
            )

            holder.dayText.alpha =
                if (item.isCurrentMonth) 1f else 0.55f

            holder.root.background = when {

                item.isSelected -> roundedBackground(
                    "#68452F",
                    9f
                )

                item.isToday -> roundedBackground(
                    "#EFE5DA",
                    9f
                )

                else -> roundedBackground(
                    "#FFFDF9",
                    9f
                )
            }

            holder.appointmentDot.visibility =
                if (item.appointmentCount > 0) {
                    View.VISIBLE
                } else {
                    View.INVISIBLE
                }

            holder.appointmentDot.background =
                roundedBackground(
                    if (item.isSelected) "#FFFFFF" else "#C59A70",
                    20f
                )

            holder.root.contentDescription =
                buildString {

                    append(
                        formatSelectedDate(item.date.time)
                    )

                    if (item.appointmentCount > 0) {
                        append(
                            ", ${item.appointmentCount} appointments"
                        )
                    }

                    if (item.isSelected) {
                        append(", selected")
                    }
                }

            holder.root.setOnClickListener {

                onDateSelected(
                    item.date.clone() as Calendar
                )
            }
        }

        override fun getItemCount(): Int {
            return items.size
        }
    }

    private class CalendarDayViewHolder(
        val root: LinearLayout,
        val dayText: TextView,
        val appointmentDot: View
    ) : RecyclerView.ViewHolder(root)

    // =====================================================
    // DAILY BOOKINGS ADAPTER
    // =====================================================

    private inner class DayBookingsAdapter(
        private val onBookingSelected: (ZayugBooking) -> Unit
    ) : RecyclerView.Adapter<DayBookingViewHolder>() {

        private var items: List<ZayugBooking> = emptyList()

        fun submitItems(newItems: List<ZayugBooking>) {

            items = newItems.sortedBy {
                it.appointmentTime
            }

            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int
        ): DayBookingViewHolder {

            val context = parent.context

            val card = LinearLayout(context).apply {

                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL

                background = roundedBackground(
                    "#FFFDF9",
                    13f,
                    "#EFE7DF"
                )

                setPadding(
                    dp(12),
                    dp(12),
                    dp(12),
                    dp(12)
                )

                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(9)
                }

                isClickable = true
                isFocusable = true
            }

            val timePanel = LinearLayout(context).apply {

                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER

                background = roundedBackground(
                    "#EFE5DA",
                    10f
                )

                setPadding(
                    dp(7),
                    dp(10),
                    dp(7),
                    dp(10)
                )

                layoutParams = LinearLayout.LayoutParams(
                    dp(74),
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }

            val timeText = TextView(context).apply {

                gravity = Gravity.CENTER

                setTextSize(
                    TypedValue.COMPLEX_UNIT_SP,
                    12f
                )

                setTextColor(
                    Color.parseColor("#68452F")
                )

                setTypeface(null, Typeface.BOLD)
            }

            val timeCaption = TextView(context).apply {

                text = "APPOINTMENT"

                gravity = Gravity.CENTER

                setTextSize(
                    TypedValue.COMPLEX_UNIT_SP,
                    8f
                )

                setTextColor(
                    Color.parseColor("#82756A")
                )

                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(5)
                }
            }

            timePanel.addView(timeText)
            timePanel.addView(timeCaption)

            val content = LinearLayout(context).apply {

                orientation = LinearLayout.VERTICAL

                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply {
                    marginStart = dp(12)
                }
            }

            val topRow = LinearLayout(context).apply {

                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val customerName = TextView(context).apply {

                setTextSize(
                    TypedValue.COMPLEX_UNIT_SP,
                    13f
                )

                setTextColor(
                    Color.parseColor("#2C211A")
                )

                setTypeface(null, Typeface.BOLD)

                maxLines = 1

                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }

            val statusText = TextView(context).apply {

                setTextSize(
                    TypedValue.COMPLEX_UNIT_SP,
                    9f
                )

                setTypeface(null, Typeface.BOLD)

                setPadding(
                    dp(7),
                    dp(4),
                    dp(7),
                    dp(4)
                )

                maxLines = 1
            }

            topRow.addView(customerName)
            topRow.addView(statusText)

            val serviceText = TextView(context).apply {

                setTextSize(
                    TypedValue.COMPLEX_UNIT_SP,
                    11f
                )

                setTextColor(
                    Color.parseColor("#82756A")
                )

                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(5)
                }
            }

            val footer = LinearLayout(context).apply {

                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL

                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(7)
                }
            }

            val referenceText = TextView(context).apply {

                setTextSize(
                    TypedValue.COMPLEX_UNIT_SP,
                    9f
                )

                setTextColor(
                    Color.parseColor("#A3978B")
                )

                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }

            val priceText = TextView(context).apply {

                setTextSize(
                    TypedValue.COMPLEX_UNIT_SP,
                    11f
                )

                setTextColor(
                    Color.parseColor("#68452F")
                )

                setTypeface(null, Typeface.BOLD)
            }

            footer.addView(referenceText)
            footer.addView(priceText)

            content.addView(topRow)
            content.addView(serviceText)
            content.addView(footer)

            card.addView(timePanel)
            card.addView(content)

            return DayBookingViewHolder(
                card,
                timeText,
                customerName,
                statusText,
                serviceText,
                referenceText,
                priceText
            )
        }

        override fun onBindViewHolder(
            holder: DayBookingViewHolder,
            position: Int
        ) {

            val booking = items[position]

            holder.timeText.text =
                formatAppointmentTime(booking.appointmentTime)

            holder.customerName.text =
                booking.customerName.ifBlank {
                    "Customer"
                }

            holder.statusText.text =
                booking.status

            holder.statusText.setTextColor(
                Color.parseColor(
                    getStatusTextColor(booking.status)
                )
            )

            holder.statusText.background =
                roundedBackground(
                    getStatusBackgroundColor(booking.status),
                    20f
                )

            val service = listOf(
                booking.service,
                booking.haircutStyle
            )
                .filter {
                    it.isNotBlank()
                }
                .distinct()
                .joinToString(" · ")
                .ifBlank {
                    "Barber service"
                }

            holder.serviceText.text = service

            holder.referenceText.text =
                booking.bookingId.ifBlank {
                    "Reference unavailable"
                }

            holder.priceText.text =
                if (booking.pricePHP > 0) {
                    String.format(
                        Locale.US,
                        "₱%.2f",
                        booking.pricePHP
                    )
                } else {
                    ""
                }

            holder.root.setOnClickListener {
                onBookingSelected(booking)
            }

            holder.root.contentDescription =
                "${booking.customerName}, ${booking.appointmentTime}, ${booking.status}. Tap for details."
        }

        override fun getItemCount(): Int {
            return items.size
        }
    }

    private class DayBookingViewHolder(
        val root: LinearLayout,
        val timeText: TextView,
        val customerName: TextView,
        val statusText: TextView,
        val serviceText: TextView,
        val referenceText: TextView,
        val priceText: TextView
    ) : RecyclerView.ViewHolder(root)

    // =====================================================
    // APPOINTMENT STATUS
    // =====================================================

    private fun isActiveAppointment(status: String): Boolean {

        return !(
                status.equals("cancelled", true) ||
                        status.equals("canceled", true) ||
                        status.equals("rejected", true) ||
                        status.equals("no-show", true)
                )
    }

    // =====================================================
    // STATUS COLORS
    // =====================================================

    private fun getStatusTextColor(status: String): String {

        return when {

            status.equals("confirmed", true) ||
                    status.equals("completed", true) ->
                "#2F7757"

            status.contains("pending", true) ->
                "#8B5A13"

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
    // DATE AND TIME FORMATTING
    // =====================================================

    private fun formatMonth(date: Date): String {

        return SimpleDateFormat(
            "MMMM yyyy",
            Locale.US
        ).apply {
            timeZone = MANILA_TIME_ZONE
        }.format(date)
    }

    private fun formatSelectedDate(date: Date): String {

        return SimpleDateFormat(
            "EEEE, MMMM d, yyyy",
            Locale.US
        ).apply {
            timeZone = MANILA_TIME_ZONE
        }.format(date)
    }

    private fun formatDateKey(date: Date): String {

        return SimpleDateFormat(
            "yyyy-MM-dd",
            Locale.US
        ).apply {
            timeZone = MANILA_TIME_ZONE
        }.format(date)
    }

    private fun getTodayDateKey(): String {
        return formatDateKey(Date())
    }

    private fun formatAppointmentDate(date: String): String {

        if (date.isBlank()) return "Not specified"

        return try {

            val parser = SimpleDateFormat(
                "yyyy-MM-dd",
                Locale.US
            ).apply {
                isLenient = false
                timeZone = MANILA_TIME_ZONE
            }

            val parsed = parser.parse(date)
                ?: return date

            SimpleDateFormat(
                "EEE, MMM d, yyyy",
                Locale.US
            ).apply {
                timeZone = MANILA_TIME_ZONE
            }.format(parsed)

        } catch (exception: Exception) {

            Log.w(
                TAG,
                "Unable to format date: $date",
                exception
            )

            date
        }
    }

    private fun formatAppointmentTime(time: String): String {

        if (time.isBlank()) return "Not specified"

        return try {

            val parser = SimpleDateFormat(
                "HH:mm",
                Locale.US
            ).apply {
                isLenient = false
            }

            val parsed = parser.parse(time)
                ?: return time

            SimpleDateFormat(
                "h:mm a",
                Locale.US
            ).format(parsed)

        } catch (exception: Exception) {

            time
        }
    }

    private fun formatBookingCount(count: Int): String {

        return "$count booking${if (count == 1) "" else "s"}"
    }

    // =====================================================
    // MANILA CALENDAR
    // =====================================================

    private fun createManilaCalendar(): Calendar {

        return Calendar.getInstance(
            MANILA_TIME_ZONE,
            Locale.US
        )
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

        return (
                value * resources.displayMetrics.density
                ).toInt()
    }

    private fun dp(value: Float): Int {

        return (
                value * resources.displayMetrics.density
                ).toInt()
    }

    // =====================================================
    // FRAGMENT CLEANUP
    // =====================================================

    override fun onDestroyView() {

        bookingsListener?.remove()
        bookingsListener = null

        calendarAdapter = null
        bookingsAdapter = null

        tvCalendarMonth = null
        tvSelectedCalendarDate = null
        tvSelectedDayBookingCount = null

        tvSelectedDayAvailability = null
        tvSelectedDayAvailabilityDetails = null

        rvCalendarDays = null
        rvDayBookings = null

        layoutDayBookingsEmpty = null

        btnPreviousMonth = null
        btnNextMonth = null
        btnCalendarToday = null

        super.onDestroyView()
    }
}
