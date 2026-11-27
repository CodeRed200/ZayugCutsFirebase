
@file:Suppress("PackageName", "SpellCheckingInspection")

package com.example.zayugcuts.Fragment

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.graphics.toColorInt
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.zayugcuts.MainActivity
import com.example.zayugcuts.R
import com.example.zayugcuts.ZayugBooking
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.QuerySnapshot
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.Executors

class BookingsFragment : Fragment(R.layout.fragment_bookings) {

    companion object {
        private const val TAG = "BookingsFragment"

        private const val APPS_SCRIPT_WEB_APP_URL =
            "https://script.google.com/macros/s/AKfycbzgPWj5Bcv6ngYQOZovHyn7Q--PUGLEqm_rJjzA7dZugcwhPMf3u6GOY_aG1yVOLLEQ/exec"

        private const val STATUS_ALL = "All statuses"

        private val STATUS_FILTERS = listOf(
            STATUS_ALL,
            "Pending confirmation",
            "Confirmed",
            "Completed",
            "No-show",
            "Cancelled",
            "Rejected"
        )

        private const val BROWN = "#68452F"
        private const val DARK = "#2C211A"
        private const val MUTED = "#82756A"
        private const val BORDER = "#E7DDD2"
        private const val WHITE = "#FFFDF9"
        private const val GREEN = "#2F7757"
        private const val RED = "#A84338"
        private const val AMBER = "#8B5A13"
    }

    // ---------------------------------------------------------
    // FIREBASE
    // ---------------------------------------------------------

    private val firestore: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance()
    }

    private var bookingsListener: ListenerRegistration? = null

    private val executor = Executors.newSingleThreadExecutor()

    private var allBookings: List<ZayugBooking> = emptyList()

    private val updatingBookingIds = mutableSetOf<String>()

    // ---------------------------------------------------------
    // UI REFERENCES
    // ---------------------------------------------------------

    private var totalBookingsView: TextView? = null
    private var resultLabelView: TextView? = null

    private var searchInput: EditText? = null
    private var statusSpinner: Spinner? = null
    private var resetFiltersView: TextView? = null

    private var bookingsRecycler: RecyclerView? = null
    private var emptyLayout: View? = null
    private var emptyMessage: TextView? = null
    private var progressBookings: View? = null

    private var recyclerAdapter: BookingAdapter? = null
    private var statusAdapter: BookingStatusAdapter? = null

    private var selectedStatus = STATUS_ALL
    private var searchQuery = ""

    // ---------------------------------------------------------
    // LIFECYCLE
    // ---------------------------------------------------------

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        bindViews(view)
        setupRecyclerView()
        setupStatusDropdown()
        setupSearch()
        setupResetFilters()

        progressBookings?.visibility = View.VISIBLE
        bookingsRecycler?.visibility = View.GONE
        emptyLayout?.visibility = View.GONE
    }

    override fun onStart() {
        super.onStart()
        startBookingsListener()
    }

    override fun onStop() {
        removeBookingsListener()
        super.onStop()
    }

    override fun onDestroyView() {
        removeBookingsListener()

        searchInput?.removeTextChangedListener(searchWatcher)

        bookingsRecycler?.adapter = null

        totalBookingsView = null
        resultLabelView = null
        searchInput = null
        statusSpinner = null
        resetFiltersView = null

        bookingsRecycler = null
        emptyLayout = null
        emptyMessage = null
        progressBookings = null

        recyclerAdapter = null
        statusAdapter = null

        super.onDestroyView()
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }

    // ---------------------------------------------------------
    // BIND XML VIEWS
    // ---------------------------------------------------------

    private fun bindViews(root: View) {
        totalBookingsView =
            root.findViewById(R.id.tvTotalBookings)

        resultLabelView =
            root.findViewById(R.id.tvBookingResultLabel)

        searchInput =
            root.findViewById(R.id.etBookingSearch)

        statusSpinner =
            root.findViewById(R.id.spinnerBookingStatus)

        resetFiltersView =
            root.findViewById(R.id.btnResetBookingFilters)

        bookingsRecycler =
            root.findViewById(R.id.rvBookings)

        emptyLayout =
            root.findViewById(R.id.layoutBookingEmpty)

        emptyMessage =
            root.findViewById(R.id.tvBookingEmptyMessage)

        progressBookings =
            root.findViewById(R.id.progressBookings)
    }

    // ---------------------------------------------------------
    // RECYCLER VIEW
    // ---------------------------------------------------------

    private fun setupRecyclerView() {
        val recycler = bookingsRecycler ?: return

        recyclerAdapter = BookingAdapter()

        recycler.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = recyclerAdapter
            setHasFixedSize(false)
            itemAnimator = null
            isNestedScrollingEnabled = true
        }
    }

    // ---------------------------------------------------------
    // STATUS DROPDOWN
    // ---------------------------------------------------------

    private fun setupStatusDropdown() {
        val spinner = statusSpinner ?: return
        val context = requireContext()

        spinner.background = ContextCompat.getDrawable(
            context,
            R.drawable.bg_booking_spinner
        )

        spinner.setPopupBackgroundDrawable(
            ContextCompat.getDrawable(
                context,
                R.drawable.bg_booking_spinner_popup
            )
        )

        spinner.dropDownVerticalOffset = dp(6)
        spinner.dropDownWidth = ViewGroup.LayoutParams.MATCH_PARENT

        statusAdapter = BookingStatusAdapter(
            context,
            STATUS_FILTERS
        )

        spinner.adapter = statusAdapter
        spinner.setSelection(0, false)

        spinner.onItemSelectedListener =
            object : android.widget.AdapterView.OnItemSelectedListener {

                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long
                ) {
                    selectedStatus = STATUS_FILTERS.getOrElse(position) {
                        STATUS_ALL
                    }

                    statusAdapter?.setSelectedPosition(position)
                    renderBookings()
                }

                override fun onNothingSelected(
                    parent: android.widget.AdapterView<*>?
                ) = Unit
            }
    }

    // ---------------------------------------------------------
    // CUSTOM DROPDOWN ADAPTER
    // ---------------------------------------------------------

    private inner class BookingStatusAdapter(
        private val adapterContext: Context,
        options: List<String>
    ) : ArrayAdapter<String>(
        adapterContext,
        0,
        options
    ) {

        private var selectedPosition = 0

        fun setSelectedPosition(position: Int) {
            selectedPosition = position
            notifyDataSetChanged()
        }

        override fun getView(
            position: Int,
            convertView: View?,
            parent: ViewGroup
        ): View {
            return createStatusText(
                position = position,
                convertView = convertView,
                dropdown = false
            )
        }

        override fun getDropDownView(
            position: Int,
            convertView: View?,
            parent: ViewGroup
        ): View {
            return createStatusText(
                position = position,
                convertView = convertView,
                dropdown = true
            )
        }

        private fun createStatusText(
            position: Int,
            convertView: View?,
            dropdown: Boolean
        ): TextView {

            val textView = convertView as? TextView
                ?: TextView(adapterContext)

            val selected = position == selectedPosition

            textView.text = getItem(position).orEmpty()
            textView.textSize = 13f
            textView.gravity = Gravity.CENTER_VERTICAL
            textView.maxLines = 1

            textView.typeface = if (selected) {
                Typeface.DEFAULT_BOLD
            } else {
                Typeface.DEFAULT
            }

            textView.setPadding(
                dp(15),
                dp(12),
                dp(15),
                dp(12)
            )

            textView.minimumHeight = dp(48)

            if (dropdown) {
                textView.setTextColor(
                    if (selected) {
                        BROWN.toColorInt()
                    } else {
                        DARK.toColorInt()
                    }
                )

                textView.background = GradientDrawable().apply {
                    setColor(
                        if (selected) {
                            "#F2E5D8".toColorInt()
                        } else {
                            Color.TRANSPARENT
                        }
                    )
                    cornerRadius = dp(9).toFloat()
                }

                textView.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    null,
                    null,
                    null,
                    null
                )

            } else {
                textView.setTextColor(BROWN.toColorInt())
                textView.setBackgroundColor(Color.TRANSPARENT)

                val arrow = ContextCompat.getDrawable(
                    adapterContext,
                    R.drawable.ic_booking_dropdown
                )

                textView.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    null,
                    null,
                    arrow,
                    null
                )

                textView.compoundDrawablePadding = dp(8)
            }

            return textView
        }
    }

    // ---------------------------------------------------------
    // SEARCH
    // ---------------------------------------------------------

    private val searchWatcher = object : TextWatcher {

        override fun beforeTextChanged(
            s: CharSequence?,
            start: Int,
            count: Int,
            after: Int
        ) = Unit

        override fun onTextChanged(
            s: CharSequence?,
            start: Int,
            before: Int,
            count: Int
        ) {
            searchQuery = s
                ?.toString()
                ?.trim()
                ?.lowercase(Locale.ROOT)
                .orEmpty()

            renderBookings()
        }

        override fun afterTextChanged(s: Editable?) = Unit
    }

    private fun setupSearch() {
        searchInput?.removeTextChangedListener(searchWatcher)
        searchInput?.addTextChangedListener(searchWatcher)
    }

    // ---------------------------------------------------------
    // RESET FILTERS
    // ---------------------------------------------------------

    private fun setupResetFilters() {
        resetFiltersView?.setOnClickListener {
            searchInput?.setText("")

            selectedStatus = STATUS_ALL

            statusSpinner?.setSelection(0)
            statusAdapter?.setSelectedPosition(0)

            renderBookings()
        }
    }

    // ---------------------------------------------------------
    // FIRESTORE REAL-TIME LISTENER
    // ---------------------------------------------------------

    private fun startBookingsListener() {
        if (bookingsListener != null) return

        progressBookings?.visibility = View.VISIBLE

        bookingsListener = firestore
            .collection("bookings")
            .addSnapshotListener { snapshot: QuerySnapshot?,
                                   error: FirebaseFirestoreException? ->

                if (!isAdded || view == null) {
                    return@addSnapshotListener
                }

                progressBookings?.visibility = View.GONE

                if (error != null) {
                    android.util.Log.e(
                        TAG,
                        "Firestore booking listener failed.",
                        error
                    )

                    if (allBookings.isEmpty()) {
                        showEmptyState(
                            getString(
                                R.string.bookings_connection_error
                            )
                        )
                    } else {
                        showToast(
                            getString(
                                R.string.bookings_connection_warning
                            )
                        )
                    }

                    return@addSnapshotListener
                }

                if (snapshot == null) return@addSnapshotListener

                allBookings = snapshot.documents.map { document: DocumentSnapshot ->
                    mapBooking(document)
                }.sortedWith(
                    compareBy<ZayugBooking> {
                        it.appointmentDate
                    }.thenBy {
                        it.appointmentTime
                    }
                )

                updateTotalBookings()
                renderBookings()

                android.util.Log.d(
                    TAG,
                    "Loaded ${allBookings.size} bookings."
                )
            }
    }

    private fun removeBookingsListener() {
        bookingsListener?.remove()
        bookingsListener = null
    }

    // ---------------------------------------------------------
    // MAP FIRESTORE DOCUMENT
    // ---------------------------------------------------------

    private fun mapBooking(
        document: DocumentSnapshot
    ): ZayugBooking {

        return ZayugBooking(
            documentId = document.id,

            bookingId = document.getString("bookingId")
                ?: document.id,

            customerName = document.getString("customerName")
                .orEmpty(),

            phoneNumber = document.getString("phoneNumber")
                .orEmpty(),

            email = document.getString("email")
                .orEmpty(),

            service = document.getString("service")
                .orEmpty(),

            pricePHP = (document.get("pricePHP") as? Number)
                ?.toDouble() ?: 0.0,

            appointmentDate = document.getString("appointmentDate")
                .orEmpty(),

            appointmentTime = document.getString("appointmentTime")
                .orEmpty(),

            notes = document.getString("notes")
                .orEmpty(),

            status = document.getString("status")
                ?: "Pending confirmation",

            haircutStyle = document.getString("haircutStyle")
                .orEmpty(),

            rowNumber = (document.get("rowNumber") as? Number)
                ?.toInt() ?: 0,

            submittedAt = document.getTimestamp("submittedAt")
        )
    }

    // ---------------------------------------------------------
    // TOTAL BOOKINGS
    // ---------------------------------------------------------

    private fun updateTotalBookings() {
        totalBookingsView?.text = allBookings.size.toString()
    }

    // ---------------------------------------------------------
    // FILTER BOOKINGS
    // ---------------------------------------------------------

    private fun getFilteredBookings(): List<ZayugBooking> {
        return allBookings.filter { booking: ZayugBooking ->

            val matchesStatus = when (selectedStatus) {
                STATUS_ALL -> true

                "Pending confirmation" ->
                    isPending(booking.status)

                else -> booking.status.equals(
                    selectedStatus,
                    ignoreCase = true
                )
            }

            val searchableText = listOf(
                booking.bookingId,
                booking.documentId,
                booking.customerName,
                booking.phoneNumber,
                booking.email,
                booking.service,
                booking.haircutStyle,
                booking.status,
                booking.appointmentDate,
                booking.appointmentTime,
                booking.notes
            ).joinToString(" ").lowercase(Locale.ROOT)

            val matchesSearch =
                searchQuery.isBlank() ||
                        searchableText.contains(searchQuery)

            matchesStatus && matchesSearch
        }
    }

    private fun isPending(status: String): Boolean {
        return status.trim()
            .lowercase(Locale.ROOT)
            .contains("pending")
    }

    private fun isConfirmed(status: String): Boolean {
        return status.trim().equals(
            "Confirmed",
            ignoreCase = true
        )
    }

    // ---------------------------------------------------------
    // RENDER BOOKINGS
    // ---------------------------------------------------------

    private fun renderBookings() {
        if (!isAdded || view == null) return

        val filteredBookings = getFilteredBookings()

        resultLabelView?.text = if (
            selectedStatus == STATUS_ALL &&
            searchQuery.isBlank()
        ) {
            getString(R.string.bookings_result_all)
        } else {
            getString(
                R.string.bookings_result_filtered,
                filteredBookings.size
            )
        }

        if (filteredBookings.isEmpty()) {
            bookingsRecycler?.visibility = View.GONE
            emptyLayout?.visibility = View.VISIBLE

            emptyMessage?.text = when {
                searchQuery.isNotBlank() ->
                    getString(R.string.bookings_empty_search)

                selectedStatus != STATUS_ALL ->
                    getString(
                        R.string.bookings_empty_filter,
                        selectedStatus
                    )

                else ->
                    getString(R.string.bookings_empty_default)
            }

            return
        }

        emptyLayout?.visibility = View.GONE
        bookingsRecycler?.visibility = View.VISIBLE

        recyclerAdapter?.submitList(filteredBookings)
    }

    private fun showEmptyState(message: String) {
        bookingsRecycler?.visibility = View.GONE
        emptyLayout?.visibility = View.VISIBLE
        emptyMessage?.text = message
    }

    // ---------------------------------------------------------
    // BOOKING RECYCLER ADAPTER
    // ---------------------------------------------------------

    private inner class BookingAdapter :
        ListAdapter<ZayugBooking, BookingAdapter.BookingViewHolder>(
            object : DiffUtil.ItemCallback<ZayugBooking>() {

                override fun areItemsTheSame(
                    oldItem: ZayugBooking,
                    newItem: ZayugBooking
                ): Boolean {
                    return oldItem.documentId == newItem.documentId
                }

                override fun areContentsTheSame(
                    oldItem: ZayugBooking,
                    newItem: ZayugBooking
                ): Boolean {
                    return oldItem == newItem
                }
            }
        ) {

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int
        ): BookingViewHolder {

            val itemView = layoutInflater.inflate(
                R.layout.item_booking,
                parent,
                false
            )

            return BookingViewHolder(itemView)
        }

        override fun onBindViewHolder(
            holder: BookingViewHolder,
            position: Int
        ) {
            holder.bind(getItem(position))
        }

        fun refreshBooking(documentId: String) {
            val position = currentList.indexOfFirst { booking ->
                booking.documentId == documentId
            }

            if (position >= 0) {
                notifyItemChanged(position)
            }
        }

        inner class BookingViewHolder(
            itemView: View
        ) : RecyclerView.ViewHolder(itemView) {

            private val initials: TextView =
                itemView.findViewById(R.id.tvCustomerInitials)

            private val customerName: TextView =
                itemView.findViewById(R.id.tvCustomerName)

            private val customerPhone: TextView =
                itemView.findViewById(R.id.tvCustomerPhone)

            private val customerEmail: TextView =
                itemView.findViewById(R.id.tvCustomerEmail)

            private val bookingStatus: TextView =
                itemView.findViewById(R.id.tvBookingStatus)

            private val bookingId: TextView =
                itemView.findViewById(R.id.tvBookingId)

            private val service: TextView =
                itemView.findViewById(R.id.tvBookingService)

            private val price: TextView =
                itemView.findViewById(R.id.tvBookingPrice)

            private val haircutContainer: View =
                itemView.findViewById(R.id.layoutHaircutStyle)

            private val haircutStyle: TextView =
                itemView.findViewById(R.id.tvBookingHaircutStyle)

            private val appointmentDate: TextView =
                itemView.findViewById(R.id.tvBookingDate)

            private val appointmentTime: TextView =
                itemView.findViewById(R.id.tvBookingTime)

            private val notesContainer: View =
                itemView.findViewById(R.id.layoutBookingNotes)

            private val notes: TextView =
                itemView.findViewById(R.id.tvBookingNotes)

            private val pendingActions: View =
                itemView.findViewById(R.id.layoutPendingActions)

            private val confirmedActions: View =
                itemView.findViewById(R.id.layoutConfirmedActions)

            private val acceptButton: View =
                itemView.findViewById(R.id.btnAccept)

            private val rejectButton: View =
                itemView.findViewById(R.id.btnReject)

            private val completeButton: View =
                itemView.findViewById(R.id.btnComplete)

            private val noShowButton: View =
                itemView.findViewById(R.id.btnNoShow)

            private val cancelButton: View =
                itemView.findViewById(R.id.btnCancel)

            private val noActionsMessage: TextView =
                itemView.findViewById(R.id.tvNoBookingActions)

            fun bind(booking: ZayugBooking) {
                bindCustomer(booking)
                bindAppointment(booking)
                bindStatus(booking)
                bindActions(booking)

                itemView.setOnClickListener {
                    showBookingDetails(booking)
                }
            }

            private fun bindCustomer(booking: ZayugBooking) {
                customerName.text = booking.customerName.ifBlank {
                    getString(R.string.bookings_customer_fallback)
                }

                initials.text = getInitials(booking.customerName)

                customerPhone.text = booking.phoneNumber
                customerPhone.visibility = if (
                    booking.phoneNumber.isBlank()
                ) {
                    View.GONE
                } else {
                    View.VISIBLE
                }

                customerEmail.text = booking.email
                customerEmail.visibility = if (
                    booking.email.isBlank()
                ) {
                    View.GONE
                } else {
                    View.VISIBLE
                }

                bookingId.text = getString(
                    R.string.bookings_reference_format,
                    booking.bookingId.ifBlank {
                        booking.documentId
                    }
                )
            }

            private fun bindAppointment(booking: ZayugBooking) {
                service.text = booking.service.ifBlank {
                    getString(R.string.bookings_service_fallback)
                }

                price.text = formatCurrency(booking.pricePHP)

                haircutContainer.visibility = if (
                    booking.haircutStyle.isBlank()
                ) {
                    View.GONE
                } else {
                    View.VISIBLE
                }

                haircutStyle.text = booking.haircutStyle

                appointmentDate.text =
                    formatDate(booking.appointmentDate)

                appointmentTime.text =
                    formatTime(booking.appointmentTime)

                notesContainer.visibility = if (
                    booking.notes.isBlank()
                ) {
                    View.GONE
                } else {
                    View.VISIBLE
                }

                notes.text = booking.notes
            }

            private fun bindStatus(booking: ZayugBooking) {
                bookingStatus.text = booking.status
                styleStatusBadge(bookingStatus, booking.status)
            }

            private fun bindActions(booking: ZayugBooking) {
                val pending = isPending(booking.status)
                val confirmed = isConfirmed(booking.status)

                pendingActions.visibility = if (pending) {
                    View.VISIBLE
                } else {
                    View.GONE
                }

                confirmedActions.visibility = if (confirmed) {
                    View.VISIBLE
                } else {
                    View.GONE
                }

                noActionsMessage.visibility = if (
                    pending || confirmed
                ) {
                    View.GONE
                } else {
                    View.VISIBLE
                }

                if (!pending && !confirmed) {
                    noActionsMessage.text = getString(
                        R.string.bookings_no_actions_format,
                        booking.status
                    )
                }

                val updating = updatingBookingIds.contains(
                    booking.documentId
                )

                acceptButton.isEnabled = !updating
                rejectButton.isEnabled = !updating
                completeButton.isEnabled = !updating
                noShowButton.isEnabled = !updating
                cancelButton.isEnabled = !updating

                acceptButton.setOnClickListener {
                    confirmStatusChange(booking, "Confirmed")
                }

                rejectButton.setOnClickListener {
                    confirmStatusChange(booking, "Rejected")
                }

                completeButton.setOnClickListener {
                    confirmStatusChange(booking, "Completed")
                }

                noShowButton.setOnClickListener {
                    confirmStatusChange(booking, "No-show")
                }

                cancelButton.setOnClickListener {
                    confirmStatusChange(booking, "Cancelled")
                }
            }
        }
    }

    // ---------------------------------------------------------
    // CUSTOMER INITIALS
    // ---------------------------------------------------------

    private fun getInitials(name: String): String {
        val parts = name.trim()
            .split(Regex("\\s+"))
            .filter { part -> part.isNotBlank() }

        return when {
            parts.isEmpty() -> "ZC"

            parts.size == 1 ->
                parts[0].take(2).uppercase(Locale.ROOT)

            else ->
                "${parts.first().first()}${parts.last().first()}"
                    .uppercase(Locale.ROOT)
        }
    }

    // ---------------------------------------------------------
    // BOOKING DETAILS
    // ---------------------------------------------------------

    private fun showBookingDetails(booking: ZayugBooking) {
        val details = buildString {
            appendLine(
                getString(
                    R.string.booking_detail_reference,
                    booking.bookingId
                )
            )

            appendLine(
                getString(
                    R.string.booking_detail_customer,
                    booking.customerName
                )
            )

            appendLine(
                getString(
                    R.string.booking_detail_phone,
                    booking.phoneNumber.ifBlank {
                        getString(R.string.bookings_not_provided)
                    }
                )
            )

            appendLine(
                getString(
                    R.string.booking_detail_email,
                    booking.email.ifBlank {
                        getString(R.string.bookings_not_provided)
                    }
                )
            )

            appendLine()

            appendLine(
                getString(
                    R.string.booking_detail_service,
                    booking.service
                )
            )

            if (booking.haircutStyle.isNotBlank()) {
                appendLine(
                    getString(
                        R.string.booking_detail_hairstyle,
                        booking.haircutStyle
                    )
                )
            }

            appendLine(
                getString(
                    R.string.booking_detail_price,
                    formatCurrency(booking.pricePHP)
                )
            )

            appendLine(
                getString(
                    R.string.booking_detail_date,
                    formatDate(booking.appointmentDate)
                )
            )

            appendLine(
                getString(
                    R.string.booking_detail_time,
                    formatTime(booking.appointmentTime)
                )
            )

            appendLine(
                getString(
                    R.string.booking_detail_status,
                    booking.status
                )
            )

            appendLine()

            appendLine(
                getString(
                    R.string.booking_detail_notes,
                    booking.notes.ifBlank {
                        getString(R.string.bookings_no_notes)
                    }
                )
            )
        }

        AlertDialog.Builder(requireContext())
            .setTitle(R.string.booking_details_title)
            .setMessage(details)
            .setPositiveButton(
                R.string.bookings_close,
                null
            )
            .show()
    }

    // ---------------------------------------------------------
    // CONFIRM STATUS CHANGE
    // ---------------------------------------------------------

    private fun confirmStatusChange(
        booking: ZayugBooking,
        newStatus: String
    ) {
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.booking_confirm_update_title)
            .setMessage(
                getString(
                    R.string.booking_confirm_update_message,
                    booking.customerName,
                    newStatus
                )
            )
            .setNegativeButton(
                R.string.bookings_keep_booking,
                null
            )
            .setPositiveButton(
                R.string.bookings_continue
            ) { _, _ ->
                updateBookingStatus(booking, newStatus)
            }
            .show()
    }

    // ---------------------------------------------------------
    // UPDATE BOOKING
    // ---------------------------------------------------------

    private fun updateBookingStatus(
        booking: ZayugBooking,
        newStatus: String
    ) {
        if (booking.rowNumber < 2) {
            showToast(
                getString(R.string.bookings_missing_row)
            )
            return
        }

        val host = activity as? MainActivity ?: return

        val token = host.getAppsScriptOwnerToken()

        if (token.isBlank()) {
            showToast(
                getString(R.string.bookings_session_expired)
            )
            return
        }

        if (!updatingBookingIds.add(booking.documentId)) {
            return
        }

        recyclerAdapter?.refreshBooking(booking.documentId)

        val unknownErrorMessage = getString(
            R.string.bookings_unknown_error
        )

        val updateFailedMessage = getString(
            R.string.bookings_update_failed
        )

        executor.execute {
            try {
                val item = JSONObject().apply {
                    put("row", booking.rowNumber)
                    put("status", newStatus)
                }

                val request = JSONObject().apply {
                    put("action", "updateBooking")
                    put("token", token)
                    put("item", item)
                }

                val response = postToAppsScript(request)

                if (!response.optBoolean("success", false)) {
                    throw IOException(
                        response.optString(
                            "message",
                            updateFailedMessage
                        )
                    )
                }

                host.runOnUiThread {
                    if (!isAdded || view == null) {
                        return@runOnUiThread
                    }

                    updatingBookingIds.remove(booking.documentId)

                    allBookings = allBookings.map { existing: ZayugBooking ->
                        if (existing.documentId == booking.documentId) {
                            existing.copy(status = newStatus)
                        } else {
                            existing
                        }
                    }

                    updateTotalBookings()
                    renderBookings()

                    showToast(
                        getString(
                            R.string.bookings_update_success,
                            booking.bookingId,
                            newStatus
                        )
                    )
                }

            } catch (error: Exception) {
                android.util.Log.e(
                    TAG,
                    "Unable to update booking status.",
                    error
                )

                host.runOnUiThread {
                    if (!isAdded || view == null) {
                        return@runOnUiThread
                    }

                    updatingBookingIds.remove(booking.documentId)

                    recyclerAdapter?.refreshBooking(
                        booking.documentId
                    )

                    showToast(
                        getString(
                            R.string.bookings_update_error,
                            error.localizedMessage
                                ?: unknownErrorMessage
                        )
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------
    // APPS SCRIPT REQUEST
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
                "application/json; charset=UTF-8"
            )

            connection.setRequestProperty(
                "Accept",
                "application/json"
            )

            connection.outputStream.use { output ->
                output.write(
                    request.toString().toByteArray(Charsets.UTF_8)
                )
                output.flush()
            }

            val responseCode = connection.responseCode

            val responseStream = if (responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val responseText = responseStream
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { reader -> reader.readText() }
                .orEmpty()

            if (responseText.isBlank()) {
                throw IOException(
                    "The Apps Script server returned an empty response. HTTP $responseCode"
                )
            }

            return try {
                JSONObject(responseText)
            } catch (_: Exception) {
                throw IOException(
                    "The server returned an invalid response. Check your Apps Script deployment."
                )
            }

        } finally {
            connection.disconnect()
        }
    }

    // ---------------------------------------------------------
    // STATUS BADGE COLORS
    // ---------------------------------------------------------

    private fun styleStatusBadge(
        textView: TextView,
        status: String
    ) {
        val normalized = status
            .trim()
            .lowercase(Locale.ROOT)
            .replace(" ", "-")

        val colors = when (normalized) {
            "confirmed", "completed" -> {
                Pair(
                    "#E7F3EB".toColorInt(),
                    GREEN.toColorInt()
                )
            }

            "cancelled", "rejected", "no-show" -> {
                Pair(
                    "#F9EBE8".toColorInt(),
                    RED.toColorInt()
                )
            }

            else -> {
                Pair(
                    "#FAF2E0".toColorInt(),
                    AMBER.toColorInt()
                )
            }
        }

        val backgroundColor = colors.first
        val textColor = colors.second

        textView.setTextColor(textColor)

        textView.background = GradientDrawable().apply {
            setColor(backgroundColor)
            cornerRadius = dp(30).toFloat()
        }
    }

    // ---------------------------------------------------------
    // CURRENCY
    // ---------------------------------------------------------

    private fun formatCurrency(amount: Double): String {
        return NumberFormat.getCurrencyInstance(
            Locale.forLanguageTag("en-PH")
        ).format(amount)
    }

    // ---------------------------------------------------------
    // DATE
    // ---------------------------------------------------------

    private fun formatDate(value: String): String {
        if (value.isBlank()) {
            return getString(R.string.bookings_date_not_set)
        }

        val inputFormats = listOf(
            "yyyy-MM-dd",
            "MM/dd/yyyy",
            "MMM dd, yyyy"
        )

        for (pattern in inputFormats) {
            try {
                val input = SimpleDateFormat(
                    pattern,
                    Locale.US
                ).apply {
                    isLenient = false
                }

                val date = input.parse(value) ?: continue

                return SimpleDateFormat(
                    "MMMM dd, yyyy",
                    Locale.US
                ).format(date)

            } catch (_: Exception) {
                // Try the next supported date format.
            }
        }

        return value
    }

    // ---------------------------------------------------------
    // TIME
    // ---------------------------------------------------------

    private fun formatTime(value: String): String {
        if (value.isBlank()) {
            return getString(R.string.bookings_time_not_set)
        }

        val inputFormats = listOf(
            "HH:mm",
            "H:mm",
            "h:mm a",
            "hh:mm a"
        )

        for (pattern in inputFormats) {
            try {
                val input = SimpleDateFormat(
                    pattern,
                    Locale.US
                ).apply {
                    isLenient = false
                }

                val date = input.parse(value) ?: continue

                return SimpleDateFormat(
                    "h:mm a",
                    Locale.US
                ).format(date)

            } catch (_: Exception) {
                // Try the next supported time format.
            }
        }

        return value
    }

    // ---------------------------------------------------------
    // UTILITIES
    // ---------------------------------------------------------

    private fun dp(value: Int): Int {
        return (
                value * resources.displayMetrics.density
                ).toInt()
    }

    private fun showToast(message: String) {
        if (!isAdded) return

        Toast.makeText(
            requireContext(),
            message,
            Toast.LENGTH_LONG
        ).show()
    }
}
